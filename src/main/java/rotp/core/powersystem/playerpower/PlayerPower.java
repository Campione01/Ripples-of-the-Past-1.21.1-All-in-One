package rotp.core.powersystem.playerpower;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.playerpower.PlayerPowerDelegations;
import rotp.core.api.playerpower.PlayerPowerTransitions;
import rotp.core.api.playerpower.PlayerPowerTransitions.SlotSnapshot;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.command.commands.JojoControlsCommand;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.api.leap.LeapAccessPolicies;
import rotp.core.api.leap.LeapSource;
import rotp.core.init.ModCriteriaTriggers;
import rotp.core.network.s2c.TrPowerDataPacket;
import rotp.core.network.s2c.TrPowerTypePacket;
import rotp.core.powersystem.Moveset;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.PowerData;
import rotp.core.powersystem.PowerType;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.playerpower.packet.TrPlayerPowerLeapCooldownPacket;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.time.RateStepper;
import com.mojang.datafixers.util.Either;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.network.PacketDistributor;

public class PlayerPower extends Power<PlayerPower> {
	private static final ResourceLocation LEGACY_PILLAR_MAN_ID = JojoMod.resLoc("pillar_man");
	private static final ResourceLocation PILLAR_MAN_ID = JojoMod.resLoc("pillarman");
	protected Optional<PlayerPowerType<?>> curPowerType = Optional.empty();
	private int leapCooldown;
	@Nullable
	private PlayerPowerData temporarilySuspendedData;
	@Nullable
	private ResourceLocation temporarilySuspendedTypeId;
	private boolean reversibleExchangeInProgress;

	public PlayerPower(LivingEntity user) {
		super(user);
	}

	@Override
	public PlayerPowerType<?> getPowerType() {
		return curPowerType.orElse(null);
	}

	// made when first asked for: most entities never hold a power
	@Nullable private Map<PlayerPowerType<?>, HeldPlayerPower> heldViews;

	/**
	 * The power attached to the entity, which {@link #get} answers; this itself, unless this is the view of one held type
	 * ({@link #heldPower}). Both sides, never null.
	 */
	public PlayerPower root() {
		return this;
	}

	/** Whether the entity holds this type; false for null. Both sides. */
	public boolean holds(@Nullable PlayerPowerType<?> type) {
		return type != null && type == getPowerType();
	}

	/** {@link #holds(PlayerPowerType)} for a registry entry. Both sides. */
	public final boolean holds(Supplier<? extends PlayerPowerType<?>> type) {
		return type != null && holds(type.get());
	}

	/** The types the entity holds, unmodifiable and never null. Both sides. */
	public List<PlayerPowerType<?>> heldTypes() {
		PlayerPowerType<?> type = getPowerType();
		return type != null ? List.of(type) : List.of();
	}

	/**
	 * The power as the abilities and the data of one held type see it: {@link #getPowerType}, {@link #getCurTypeData()} and
	 * {@link #getMoveset} are that type's, the rest is shared. The same object each time; null while the type is not held.
	 * Both sides.
	 */
	@Nullable
	public PlayerPower heldPower(@Nullable PlayerPowerType<?> type) {
		if (!holds(type)) {
			return null;
		}
		if (heldViews == null) {
			heldViews = new IdentityHashMap<>();
		}
		return heldViews.computeIfAbsent(type, held -> new HeldPlayerPower(this, held));
	}

	/** {@link #heldPower} of the type with this id, the root while no such type is held. */
	@ApiStatus.Internal
	public PlayerPower ofType(@Nullable ResourceLocation typeId) {
		PlayerPowerType<?> type = getPowerType();
		return type != null && type.getId().equals(typeId) ? heldPower(type) : this;
	}

	@Override
	protected Power<?> asHeld(@Nullable PowerType type) {
		PlayerPower held = type instanceof PlayerPowerType<?> playerPowerType ? heldPower(playerPowerType) : null;
		return held != null ? held : this;
	}

	/**
	 * Checks whether a new type can be granted without forcing replacement.
	 */
	public boolean canGetPower(PlayerPowerType<?> type) {
		if (type == null) {
			return false;
		}
		PlayerPowerType<?> current = getPowerType();
		if (current == null) {
			return true;
		}
		try {
			return current.isReplaceableWith(type);
		}
		catch (RuntimeException error) {
			JojoMod.getLogger().error(
					"PlayerPower replacement policy {} -> {} failed for {}.",
					current.getId(),
					type.getId(),
					user.getScoreboardName(),
					error);
			return false;
		}
	}

	/**
	 * Grants a type on the logical server when the current type permits it.
	 */
	public boolean trySetPowerType(PlayerPowerType<?> type) {
		if (user.level().isClientSide() || !canGetPower(type)) {
			return false;
		}
		setPowerType(type);
		return true;
	}

	/**
	 * Resolves the safe target multiplier used by the Resolve award path.
	 */
	public float getTargetResolveMultiplier(
			StandPower attackingStand) {
		PlayerPowerType<?> current = getPowerType();
		if (current == null || attackingStand == null) {
			return 1.0F;
		}
		try {
			float multiplier = current.getTargetResolveMultiplier(
					this, attackingStand);
			if (Float.isFinite(multiplier) && multiplier >= 0.0F) {
				return multiplier;
			}
			JojoMod.getLogger().error(
					"PlayerPower target Resolve multiplier {} returned {} for {}.",
					current.getId(),
					multiplier,
					user.getScoreboardName());
		}
		catch (RuntimeException error) {
			JojoMod.getLogger().error(
					"PlayerPower target Resolve multiplier {} failed for {}.",
					current.getId(),
					user.getScoreboardName(),
					error);
		}
		return 0.0F;
	}

	@Override
	public void tick() {
		super.tick();
		// Frozen in stopped time: energy, blood and cooldowns wait, as 1.16 skipped the user's tick.
		if (isPausedInStoppedTime()) {
			return;
		}
		PlayerPowerData suspendedData =
				resolveTemporarilySuspendedData();
		if (suspendedData != null) {
			if (isDelegating(suspendedData.getPowerType())) {
				suspendedData.tick(this);
			}
			else {
				suspendedData
						.tickWhileTemporarilySuspended(this);
			}
		}
		if (leapCooldown > 0) {
			leapCooldown = Math.max(leapCooldown - cooldownSteps, 0);
		}
		resyncScaledCooldowns(suspendedData);
	}
	
	@Nullable private RateStepper cooldownClock;
	private int cooldownSteps = 1;
	private boolean cooldownsScaled;

	@Override
	protected void beforePowerDataTick() {
		cooldownSteps = nextCooldownSteps();
	}

	// 1, or by the user's EntityTimeRates STAND_ACTIONS rate, the rate his Stand power's cooldowns take
	private int nextCooldownSteps() {
		if (!EntityTimeRates.hasProviders() || !hasPower()) {
			cooldownClock = null;
			return 1;
		}
		float rate = EntityTimeRates.actionStepRate(user);
		if (rate == 1.0F && cooldownClock == null) {
			return 1;
		}
		if (cooldownClock == null) {
			cooldownClock = new RateStepper();
		}
		return cooldownClock.steps(rate);
	}

	/**
	 * How many ticks this power's cooldowns count down in its current tick: 1, or as many as the user's
	 * EntityTimeRates STAND_ACTIONS rate gives (0 on the ticks a slowed user's cooldowns wait, several for a sped-up
	 * one), the rate his Stand's actions and cooldowns take. The leap cooldown counts down by it, and a
	 * PlayerPowerData its ability cooldowns, in its tick and tickWhileTemporarilySuspended ({@link #cooldownSteps(Power)}).
	 */
	public int getCooldownSteps() {
		return cooldownSteps;
	}

	/** {@link #getCooldownSteps()} of a PlayerPower, 1 for any other power. */
	public static int cooldownSteps(@Nullable Power<?> power) {
		return power instanceof PlayerPower playerPower ? playerPower.getCooldownSteps() : 1;
	}

	/**
	 * A frame's partial tick on this power's cooldown clock, in cooldown ticks (the partial tick itself at rate 1): the
	 * HUD draws a PlayerPowerData's cooldown fill (getAbilityCooldownRatio) with it, so a slowed cooldown empties smoothly.
	 */
	public float getCooldownPartialTick(float partialTick) {
		RateStepper clock = cooldownClock;
		return clock != null ? clock.partialSteps(partialTick) : partialTick;
	}

	// the user's client counts its cooldowns down by itself: while they run at another rate, and once when they are back
	// to 1, the server sends what is left, so its HUD keeps up even where only the server knows the rate
	private void resyncScaledCooldowns(@Nullable PlayerPowerData suspendedData) {
		boolean scaled = cooldownClock != null && cooldownClock.rate() != 1.0F;
		if (user.level().isClientSide() || serverPlayerUser.isEmpty() || !scaled && !cooldownsScaled) {
			return;
		}
		if (scaled != cooldownsScaled || user.tickCount % 10 == 0) {
			ServerPlayer player = serverPlayerUser.get();
			PlayerPowerData curData = getCurTypeData() instanceof PlayerPowerData data ? data : null;
			if (curData != null) {
				curData.syncCooldownsAtRate(player);
			}
			if (suspendedData != null && suspendedData != curData) {
				suspendedData.syncCooldownsAtRate(player);
			}
			syncLeapCooldown();
		}
		cooldownsScaled = scaled;
	}
	
	public void setPowerType(@Nullable PlayerPowerType<?> type) {
		if (reversibleExchangeInProgress) {
			throw new IllegalStateException("PlayerPower cannot change type from an exchange callback");
		}
		PlayerPowerType<?> old = getPowerType();
		if (old != type) {
			if (!user.level().isClientSide()) {
				discardStalePowerDataForGrant(
						powerData,
						old != null ? old.getId() : null,
						type != null ? type.getId() : null);
			}
			temporarilySuspendedData = null;
			temporarilySuspendedTypeId = null;
			this.curPowerType = Optional.ofNullable(type);
			if (!user.level().isClientSide()) {
				PacketDistributor.sendToPlayersTrackingEntityAndSelf(user, new TrPowerTypePacket(user.getId(), type));
				if (user instanceof ServerPlayer player && type != null) {
					JojoControlsCommand.sendPowerControlsHint(player);
					ModCriteriaTriggers.triggerGetPower(player, this);
				}
			}
		}
		try {
			onSetPowerType(old, type);
		}
		finally {
			discardReplacedPowerData(
					powerData,
					old != null ? old.getId() : null,
					type != null ? type.getId() : null,
					false);
		}
	}

	@ApiStatus.Internal
	public void applyTrackedPowerType(
			@Nullable PlayerPowerType<?> type,
			@Nullable PlayerPowerType<?> retainedType) {
		if (!user.level().isClientSide()) {
			return;
		}
		PlayerPowerType<?> old = getPowerType();
		curPowerType = Optional.ofNullable(type);
		temporarilySuspendedData = null;
		temporarilySuspendedTypeId =
				retainedType != null ? retainedType.getId() : null;
		discardReplacedPowerData(
				powerData,
				old != null ? old.getId() : null,
				type != null ? type.getId() : null,
				retainedType != null);
		moveset = initMoveset(type);
		cachedMovesThisTick = false;
	}

	@ApiStatus.Internal
	public Optional<SlotSnapshot> snapshotReversibleSlot() {
		if (!canExchangeReversibly()) {
			return Optional.empty();
		}
		PlayerPowerType<?> type = getPowerType();
		if (type == null) {
			return Optional.of(SlotSnapshot.empty());
		}
		try {
			CompoundTag data = peekTypeDataNbt(type.getId()).orElseGet(() -> {
				PlayerPowerData defaults = type.newDataInstance();
				defaults.onInit(this);
				return defaults.serializeNBT(user.registryAccess());
			});
			return Optional.of(SlotSnapshot.of(type.getId(), data));
		}
		catch (RuntimeException error) {
			JojoMod.getLogger().error("Failed to snapshot PlayerPower for {}", user.getScoreboardName(), error);
			return Optional.empty();
		}
	}

	@ApiStatus.Internal
	public Optional<SlotSnapshot> exchangeReversibleSlot(
			@Nullable ResourceLocation expectedCurrent,
			@Nullable PlayerPowerType<?> replacementType,
			@Nullable CompoundTag archivedData) {
		if (!canExchangeReversibly()) {
			return Optional.empty();
		}
		PlayerPowerType<?> previousType = getPowerType();
		ResourceLocation previousId = previousType != null ? previousType.getId() : null;
		ResourceLocation replacementId = replacementType != null ? replacementType.getId() : null;
		if (!Objects.equals(expectedCurrent, previousId)
				|| archivedData == null && Objects.equals(previousId, replacementId)
				|| replacementType != null && PlayerPowerType.fromId(replacementId) != replacementType) {
			return Optional.empty();
		}

		Map<ResourceLocation, Either<PowerData, CompoundTag>> previousEntries = powerData;
		Moveset previousMoveset = moveset;
		float previousHealth = user.getHealth();
		SlotSnapshot displaced = SlotSnapshot.empty();
		PlayerPowerData previousData = null;
		PlayerPowerData replacementData = null;
		boolean detachedPrevious = false;
		boolean attachedReplacement = false;
		TrPowerDataPacket trackingData = null;
		TrPowerDataPacket ownerData = null;
		reversibleExchangeInProgress = true;
		try {
			// Keep lazy entry decoding and new slot construction isolated from the original storage.
			powerData = new HashMap<>(previousEntries);
			if (previousType != null) {
				Either<PowerData, CompoundTag> stored = previousEntries.get(previousId);
				if (stored != null) {
					stored.ifRight(nbt -> powerData.put(previousId, Either.right(nbt.copy())));
				}
				previousData = (PlayerPowerData) getCurTypeData();
				displaced = SlotSnapshot.of(previousId, previousData.serializeNBT(user.registryAccess()));
			}
			if (replacementType != null) {
				replacementData = Objects.requireNonNull(replacementType.newDataInstance(), "replacement data");
				if (replacementData.getPowerType() != replacementType) {
					throw new IllegalStateException("Replacement data does not belong to " + replacementId);
				}
				if (archivedData != null) {
					replacementData.deserializeNBT(user.registryAccess(), archivedData);
				}
			}
			if (previousData != null) {
				detachedPrevious = true;
				previousData.onReversiblePowerDetached(this, replacementType);
				powerData.remove(previousId);
			}
			curPowerType = Optional.ofNullable(replacementType);
			cachedMovesThisTick = false;
			if (replacementData != null) {
				powerData.put(replacementId, Either.left(replacementData));
				if (archivedData == null) {
					replacementData.onInit(this);
				}
			}
			moveset = initMoveset(replacementType);
			if (replacementData != null) {
				attachedReplacement = true;
				replacementData.onReversiblePowerAttached(this, previousType);
				// Packet construction encodes addon data and can fail. Prepare both before sending the type.
				trackingData = new TrPowerDataPacket(user.getId(), getPowerClass(), replacementData, true);
				if (serverPlayerUser.isPresent()) {
					ownerData = new TrPowerDataPacket(user.getId(), getPowerClass(), replacementData, false);
				}
			}
			user.setHealth(previousHealth);
		}
		catch (RuntimeException | Error failure) {
			if (attachedReplacement) {
				PlayerPowerData attemptedData = replacementData;
				recoverExchange(failure, () -> attemptedData.onReversiblePowerDetached(this, previousType));
			}
			curPowerType = Optional.ofNullable(previousType);
			powerData = previousEntries;
			moveset = previousMoveset;
			cachedMovesThisTick = false;
			if (detachedPrevious) {
				PlayerPowerData restoreData = previousData;
				CompoundTag restoreNbt = displaced.power().orElseThrow().powerDataNbt();
				recoverExchange(failure, () -> restoreData.deserializeNBT(user.registryAccess(), restoreNbt));
				recoverExchange(failure, () -> restoreData.onReversiblePowerAttached(this, replacementType));
			}
			recoverExchange(failure, () -> user.setHealth(previousHealth));
			JojoMod.getLogger().error("Failed to exchange PlayerPower {} -> {} for {}",
					previousId, replacementId, user.getScoreboardName(), failure);
			return Optional.empty();
		}
		finally {
			reversibleExchangeInProgress = false;
		}

		PacketDistributor.sendToPlayersTrackingEntityAndSelf(user, new TrPowerTypePacket(user.getId(), replacementType));
		if (trackingData != null) {
			PacketDistributor.sendToPlayersTrackingEntity(user, trackingData);
		}
		if (ownerData != null) {
			PacketDistributor.sendToPlayer(serverPlayerUser.orElseThrow(), ownerData);
		}
		return Optional.of(displaced);
	}

	private boolean canExchangeReversibly() {
		return user.level() instanceof ServerLevel level && level.getServer().isSameThread()
				&& temporarilySuspendedTypeId == null && !reversibleExchangeInProgress
				&& !PlayerPowerTransitions.isExchangeBlocked(user);
	}

	private static void recoverExchange(Throwable failure, Runnable recovery) {
		try {
			recovery.run();
		}
		catch (RuntimeException | Error recoveryFailure) {
			addSuppressedIfDistinct(failure, recoveryFailure);
		}
	}

	/**
	 * Installs a fresh temporary power without clearing the retained power.
	 * Addons should call this through PlayerPowerTransitions.
	 */
	@ApiStatus.Internal
	public boolean beginTemporaryTransition(
			PlayerPowerType<?> temporaryType) {
		if (temporaryType == null || user.level().isClientSide()) {
			return false;
		}
		if (temporarilySuspendedTypeId != null || reversibleExchangeInProgress) {
			return false;
		}
		PlayerPowerType<?> previousType = getPowerType();
		PowerData previousUntypedData = getCurTypeData();
		if (previousType == null
				|| previousUntypedData == null
				|| previousType == temporaryType
				|| !(previousUntypedData
						instanceof PlayerPowerData previousData)) {
			return false;
		}

		ResourceLocation temporaryId = temporaryType.getId();
		Either<PowerData, CompoundTag> previousTemporaryEntry =
				powerData.get(temporaryId);
		PlayerPowerData temporaryData =
				temporaryType.newDataInstance();
		boolean delegates = PlayerPowerDelegations.delegates(
				this, temporaryType, previousType);
		TemporarySuspensionAttempt suspension =
				new TemporarySuspensionAttempt();
		try {
			if (!delegates) {
				suspension.run(() ->
						previousData.onTemporaryPowerSuspended(
								this, temporaryType));
			}
			powerData.put(temporaryId, Either.left(temporaryData));
			temporarilySuspendedData = previousData;
			temporarilySuspendedTypeId = previousType.getId();
			curPowerType = Optional.of(temporaryType);
			moveset = initMoveset(temporaryType);
			temporaryData.onInit(this);
			temporaryData.onPowerGiven(
					this, previousType, previousData);
		}
		catch (RuntimeException | Error error) {
			try {
				temporaryData.onTemporaryPowerEnded(
						this, this, previousType);
			}
			catch (RuntimeException | Error cleanupError) {
				addSuppressedIfDistinct(error, cleanupError);
			}
			if (previousTemporaryEntry != null) {
				powerData.put(
						temporaryId, previousTemporaryEntry);
			}
			else {
				powerData.remove(temporaryId);
			}
			curPowerType = Optional.of(previousType);
			temporarilySuspendedData = null;
			temporarilySuspendedTypeId = null;
			try {
				moveset = initMoveset(previousType);
			}
			catch (RuntimeException | Error rollbackError) {
				moveset = null;
				addSuppressedIfDistinct(error, rollbackError);
			}
			suspension.restoreAfterFailure(
					() -> previousData.onTemporaryPowerRestored(
							this, temporaryType),
					error);
			JojoMod.getLogger().error(
					"Failed to install temporary PlayerPower {} for {}",
					temporaryId,
					user.getScoreboardName(),
					error);
			return false;
		}

		syncTemporaryTransition(
				temporaryData, true);
		return true;
	}

	static final class TemporarySuspensionAttempt {
		private boolean attempted;

		void run(Runnable suspension) {
			attempted = true;
			suspension.run();
		}

		void restoreAfterFailure(
				Runnable restoration, Throwable failure) {
			if (!attempted) {
				return;
			}
			try {
				restoration.run();
			}
			catch (RuntimeException | Error restoreFailure) {
				addSuppressedIfDistinct(failure, restoreFailure);
			}
		}
	}

	static void addSuppressedIfDistinct(
			Throwable failure, Throwable secondary) {
		if (secondary != failure) {
			failure.addSuppressed(secondary);
		}
	}

	/**
	 * Restores retained data on the same entity without normal clear/grant
	 * callbacks.
	 */
	@ApiStatus.Internal
	public boolean endTemporaryTransition() {
		if (user.level().isClientSide() || reversibleExchangeInProgress) {
			return false;
		}
		PlayerPowerType<?> temporaryType = getPowerType();
		PlayerPowerType<?> retainedType =
				getRetainedTemporaryType();
		PlayerPowerData retainedData =
				resolveTemporarilySuspendedData();
		PowerData temporaryUntypedData = getCurTypeData();
		if (temporaryType == null
				|| retainedType == null
				|| retainedData == null
				|| !(temporaryUntypedData
						instanceof PlayerPowerData temporaryData)) {
			return false;
		}
		boolean delegated = PlayerPowerDelegations.delegates(
				this, temporaryType, retainedType);
		Moveset retainedMoveset;
		try {
			retainedMoveset = initMoveset(retainedType);
		}
		catch (RuntimeException | Error error) {
			JojoMod.getLogger().error(
					"Failed to stage retained PlayerPower moveset {} for {}",
					retainedType.getId(),
					user.getScoreboardName(),
					error);
			return false;
		}
		try {
			temporaryData.onTemporaryPowerEnded(
					this, this, retainedType);
		}
		catch (RuntimeException | Error error) {
			JojoMod.getLogger().error(
					"Failed to end temporary PlayerPower {} before restoring {} for {}",
					temporaryType.getId(),
					retainedType.getId(),
					user.getScoreboardName(),
					error);
			return false;
		}

		commitTemporaryRestore(
				powerData,
				temporaryType.getId(),
				retainedType.getId(),
				retainedData);
		curPowerType = Optional.of(retainedType);
		temporarilySuspendedData = null;
		temporarilySuspendedTypeId = null;
		moveset = retainedMoveset;
		if (!delegated) {
			try {
				retainedData.onTemporaryPowerRestored(
						this, temporaryType);
			}
			catch (RuntimeException | Error error) {
				JojoMod.getLogger().error(
						"Failed to refresh retained PlayerPower {} for {}",
						retainedType.getId(),
						user.getScoreboardName(),
						error);
			}
		}
		syncTemporaryTransition(retainedData, false);
		return true;
	}

	/**
	 * Restores retained data after a temporary-power death transition without
	 * invoking either power's normal clear/acquisition callbacks.
	 */
	@ApiStatus.Internal
	public boolean restoreTemporaryTypeData(
			PlayerPowerType<?> restoredType,
			CompoundTag restoredDataNbt,
			int deathTimeLeapCooldown,
			PlayerPower temporarySource,
			@Nullable PlayerPowerType<?> temporaryType) {
		if (restoredType == null
				|| restoredDataNbt == null
				|| temporarySource == null
				|| reversibleExchangeInProgress
				|| temporarySource.root().reversibleExchangeInProgress
				|| user.level().isClientSide()) {
			return false;
		}

		PlayerPowerData restoredData;
		Moveset restoredMoveset;
		try {
			restoredData = restoredType.newDataInstance();
			restoredData.onInit(this);
			restoredData.deserializeNBT(
					user.registryAccess(),
					restoredDataNbt.copy());
			restoredMoveset = initMoveset(restoredType);
		}
		catch (RuntimeException | Error error) {
			JojoMod.getLogger().error(
					"Failed to stage retained PlayerPower {} for {}",
					restoredType.getId(),
					user.getScoreboardName(),
					error);
			return false;
		}

		try {
			PowerData temporaryUntypedData =
					temporarySource.getCurTypeData();
			if (!(temporaryUntypedData
					instanceof PlayerPowerData temporaryData)) {
				JojoMod.getLogger().error(
						"Cannot restore PlayerPower {} for {}; temporary source {} has no PlayerPower data",
						restoredType.getId(),
						user.getScoreboardName(),
						temporarySource.getUser()
								.getScoreboardName());
				return false;
			}
			temporaryData.onTemporaryPowerEnded(
					temporarySource, this, restoredType);
		}
		catch (RuntimeException | Error error) {
			JojoMod.getLogger().error(
					"Failed to clean temporary PlayerPower {} before restoring {} for {}",
					temporaryType != null
							? temporaryType.getId()
							: "<unknown>",
					restoredType.getId(),
					user.getScoreboardName(),
					error);
			return false;
		}

		commitTemporaryRestore(
				powerData,
				temporaryType != null
						? temporaryType.getId()
						: null,
				restoredType.getId(),
				restoredData);
		curPowerType = Optional.of(restoredType);
		moveset = restoredMoveset;
		temporarilySuspendedData = null;
		temporarilySuspendedTypeId = null;
		leapCooldown = Math.max(deathTimeLeapCooldown, 0);
		try {
			restoredData.onTemporaryPowerRestored(
					this, temporaryType);
		}
		catch (RuntimeException | Error error) {
			JojoMod.getLogger().error(
					"Failed to refresh retained PlayerPower {} for {}",
					restoredType.getId(),
					user.getScoreboardName(),
					error);
		}
		syncTemporaryTransition(restoredData, false);
		syncLeapCooldown();
		return true;
	}

	@ApiStatus.Internal
	public Optional<CompoundTag> serializeRetainedTemporaryData(
			PlayerPowerType<?> retainedType) {
		if (retainedType == null
				|| !retainedType.getId().equals(
						temporarilySuspendedTypeId)) {
			return Optional.empty();
		}
		PlayerPowerData retainedData =
				resolveTemporarilySuspendedData();
		return retainedData != null
				? Optional.of(retainedData.serializeNBT(
						user.registryAccess()))
				: Optional.empty();
	}

	@Nullable
	private PlayerPowerData resolveTemporarilySuspendedData() {
		if (temporarilySuspendedData == null
				&& temporarilySuspendedTypeId != null) {
			PlayerPowerType<?> suspendedType =
					JojoRegistries.PLAYER_POWER_TYPES_REG.get(
							temporarilySuspendedTypeId);
			if (suspendedType != null
					&& suspendedType != getPowerType()) {
				PowerData data =
						getPowerTypeData(suspendedType);
				if (data instanceof PlayerPowerData playerData) {
					temporarilySuspendedData = playerData;
				}
			}
		}
		return temporarilySuspendedData;
	}

	@Nullable
	public PlayerPowerType<?> getRetainedTemporaryType() {
		return temporarilySuspendedTypeId != null
				? JojoRegistries.PLAYER_POWER_TYPES_REG.get(
						temporarilySuspendedTypeId)
				: null;
	}

	public boolean isDelegating(
			@Nullable PlayerPowerType<?> retainedType) {
		return retainedType != null
				&& PlayerPowerDelegations.delegates(
						this, getPowerType(), retainedType);
	}

	@Override
	@Nullable
	protected PowerType getMovesetPowerType(
			@Nullable PowerType currentPowerType) {
		if (currentPowerType instanceof PlayerPowerType<?>) {
			PlayerPowerType<?> delegated =
					PlayerPowerDelegations.delegatedType(this)
							.orElse(null);
			if (delegated != null) {
				return delegated;
			}
		}
		return currentPowerType;
	}

	@Override
	@Nullable
	public PowerData getDataForAbility(
			@Nullable Ability ability) {
		return super.getDataForAbility(ability);
	}

	@Override
	@Nullable
	public PowerData getDataForPowerType(
			@Nullable ResourceLocation powerTypeId) {
		PlayerPowerType<?> retainedType =
				getRetainedTemporaryType();
		if (retainedType != null
				&& retainedType.getId().equals(powerTypeId)
				&& isDelegating(retainedType)) {
			return resolveTemporarilySuspendedData();
		}
		return super.getDataForPowerType(powerTypeId);
	}

	private void syncTemporaryTransition(
			PlayerPowerData currentData,
			boolean triggerAcquisitionCriterion) {
		PacketDistributor.sendToPlayersTrackingEntityAndSelf(
				user,
				new TrPowerTypePacket(
						user.getId(),
						getPowerType(),
						getRetainedTemporaryType()));
		if (triggerAcquisitionCriterion
				&& user instanceof ServerPlayer player) {
			JojoControlsCommand.sendPowerControlsHint(player);
			ModCriteriaTriggers.triggerGetPower(player, this);
		}
		currentData.syncToAllTracking(user);
		if (user instanceof ServerPlayer player) {
			currentData.syncToPlayer(player);
		}
		PlayerPowerData retainedData =
				resolveTemporarilySuspendedData();
		if (retainedData != null && retainedData != currentData) {
			retainedData.syncToAllTracking(user);
			if (user instanceof ServerPlayer player) {
				retainedData.syncToPlayer(player);
			}
		}
	}
	
	@Override
	public boolean hasPower() {
		return curPowerType.isPresent();
	}

	public boolean isLeapUnlocked() {
		PlayerPowerType<?> powerType = getPowerType();
		return powerType != null && powerType.isLeapUnlocked(this);
	}

	public boolean canLeap() {
		PlayerPowerType<?> powerType = getPowerType();
		if (powerType == null || getLeapCooldown() > 0 || !isLeapUnlocked()) {
			return false;
		}
		return powerType.hasLeapEnergy(
						this, powerType.getLeapEnergyCost(this))
				&& LeapAccessPolicies.allowsExecution(
						user, LeapSource.PLAYER_POWER);
	}

	public void onLeap() {
		PlayerPowerType<?> powerType = getPowerType();
		if (powerType == null) {
			return;
		}
		setLeapCooldown(getLeapCooldownPeriod());
		powerType.consumeLeapEnergy(this, powerType.getLeapEnergyCost(this));
		powerType.onLeap(this);
	}

	public float leapStrength() {
		PlayerPowerType<?> powerType = getPowerType();
		if (powerType == null) {
			return 0.0F;
		}
		float strength = powerType.getLeapStrength(this);
		AttributeInstance movementSpeed = user.getAttribute(Attributes.MOVEMENT_SPEED);
		if (movementSpeed != null && movementSpeed.getBaseValue() > 0.0D) {
			strength *= (float) (movementSpeed.getValue() / movementSpeed.getBaseValue());
		}
		return strength;
	}

	public int getLeapCooldownPeriod() {
		PlayerPowerType<?> powerType = getPowerType();
		return powerType != null ? powerType.getLeapCooldownPeriod(this) : 0;
	}

	public int getLeapCooldown() {
		return leapCooldown;
	}

	public void setLeapCooldown(int cooldown) {
		int newCooldown = Math.max(cooldown, 0);
		boolean changed = this.leapCooldown != newCooldown;
		this.leapCooldown = newCooldown;
		if (changed) {
			syncLeapCooldown();
		}
	}

	public void syncLeapCooldown() {
		if (!user.level().isClientSide() && user instanceof ServerPlayer player) {
			PacketDistributor.sendToPlayer(player,
					new TrPlayerPowerLeapCooldownPacket(user.getId(), leapCooldown));
		}
	}

	// 1.16 resetCooldowns: one tracker per power, so the retained type's cooldowns go too
	public void resetAbilityCooldowns() {
		PlayerPowerData curData = getCurTypeData() instanceof PlayerPowerData data ? data : null;
		if (curData != null) {
			curData.resetAbilityCooldowns(user);
		}
		PlayerPowerData retainedData = resolveTemporarilySuspendedData();
		if (retainedData != null && retainedData != curData) {
			retainedData.resetAbilityCooldowns(user);
		}
	}

	@SuppressWarnings("unchecked")
	public <T extends PlayerPowerType<D>, D extends PlayerPowerData> Optional<D> getCurTypeData(Supplier<T> matchCurrentType) {
		if (matchCurrentType == null) {
			return Optional.empty();
		}
		T requestedType = matchCurrentType.get();
		if (requestedType == null) {
			return Optional.empty();
		}
		PlayerPowerType<?> currentType = getPowerType();
		if (requestedType == currentType) {
			return Optional.of((D) getPowerTypeData(
					requestedType));
		}
		PlayerPowerType<?> retainedType =
				getRetainedTemporaryType();
		if (requestedType == retainedType
				&& isDelegating(retainedType)) {
			return Optional.ofNullable(
					(D) resolveTemporarilySuspendedData());
		}
		return Optional.empty();
	}
	
	@Override
	public PowerClass<PlayerPower> getPowerClass() {
		return PowerClass.PLAYER_POWER;
	}
	
	/**
	 * @deprecated Placeholder. Energy will be kept in PowerData subclasses (Hamon energy in HamonData, vampire energy in VampirismData)
	 */
	@Deprecated
	public void addEnergy(float energy) {}


	@Override
	public void syncToPlayer(ServerPlayer user) {
		PacketDistributor.sendToPlayer(
				user,
				new TrPowerTypePacket(
						user.getId(),
						getPowerType(),
						getRetainedTemporaryType()));
		super.syncToPlayer(user);
		PlayerPowerData retainedData =
				resolveTemporarilySuspendedData();
		if (retainedData != null
				&& retainedData != getCurTypeData()) {
			retainedData.syncToPlayer(user);
		}
		PacketDistributor.sendToPlayer(user,
				new TrPlayerPowerLeapCooldownPacket(this.user.getId(), leapCooldown));
	}

	@Override
	public void syncToTracking(ServerPlayer player) {
		PacketDistributor.sendToPlayer(
				player,
				new TrPowerTypePacket(
						user.getId(),
						getPowerType(),
						getRetainedTemporaryType()));
		super.syncToTracking(player);
		PlayerPowerData retainedData =
				resolveTemporarilySuspendedData();
		if (retainedData != null
				&& retainedData != getCurTypeData()) {
			retainedData.syncToTracking(user, player);
		}
	}
	
	@Override
	public void onPlayerCloneData(PlayerPower newEntityData, boolean wasDeath) {
		super.onPlayerCloneData(newEntityData, wasDeath);
		PlayerPowerType<?> powerType = getPowerType();
		if (powerType != null && (!wasDeath || powerType.keepOnDeath(this))) {
			newEntityData.curPowerType = this.curPowerType;
			newEntityData.leapCooldown = this.leapCooldown;
			newEntityData.temporarilySuspendedData = null;
			newEntityData.temporarilySuspendedTypeId =
					this.temporarilySuspendedTypeId;
			newEntityData.moveset =
					newEntityData.initMoveset(powerType);
		}
		else if (wasDeath) {
			newEntityData.curPowerType = Optional.empty();
			newEntityData.moveset = null;
			newEntityData.powerData = new HashMap<>();
			newEntityData.leapCooldown = 0;
			newEntityData.temporarilySuspendedData = null;
			newEntityData.temporarilySuspendedTypeId = null;
		}
	}

	@Override
	protected Map<ResourceLocation, Either<PowerData, CompoundTag>>
	copyPowerDataForClone(
			PlayerPower newEntityData, boolean wasDeath) {
		return detachedPowerDataCopy(
				this.powerData,
				newEntityData.user.registryAccess());
	}

	static Map<ResourceLocation, Either<PowerData, CompoundTag>>
	detachedPowerDataCopy(
			Map<ResourceLocation, Either<PowerData, CompoundTag>> source,
			HolderLookup.Provider provider) {
		Map<ResourceLocation, Either<PowerData, CompoundTag>> copy =
				new HashMap<>();
		source.forEach((id, entry) -> {
			CompoundTag dataNbt = entry.map(
					data -> data.serializeNBT(provider),
					CompoundTag::copy);
			copy.put(id, Either.right(dataNbt.copy()));
		});
		return copy;
	}

	static void commitTemporaryRestore(
			Map<ResourceLocation, Either<PowerData, CompoundTag>> data,
			@Nullable ResourceLocation temporaryTypeId,
			ResourceLocation restoredTypeId,
			PlayerPowerData restoredData) {
		if (temporaryTypeId != null
				&& !temporaryTypeId.equals(restoredTypeId)) {
			data.remove(temporaryTypeId);
		}
		data.put(restoredTypeId, Either.left(restoredData));
	}

	static void discardReplacedPowerData(
			Map<ResourceLocation, Either<PowerData, CompoundTag>> data,
			@Nullable ResourceLocation previousTypeId,
			@Nullable ResourceLocation currentTypeId,
			boolean retainPreviousType) {
		if (!retainPreviousType
				&& previousTypeId != null
				&& !previousTypeId.equals(currentTypeId)) {
			data.remove(previousTypeId);
		}
	}

	static void discardStalePowerDataForGrant(
			Map<ResourceLocation, Either<PowerData, CompoundTag>> data,
			@Nullable ResourceLocation previousTypeId,
			@Nullable ResourceLocation grantedTypeId) {
		if (grantedTypeId != null
				&& !grantedTypeId.equals(previousTypeId)) {
			data.remove(grantedTypeId);
		}
	}
	
	
	@Override
	public CompoundTag serializeNBT(HolderLookup.Provider provider) {
		CompoundTag nbt = super.serializeNBT(provider);
		curPowerType.ifPresent(curType -> {
			nbt.putString("PowerType", curType.getId().toString());
		});
		nbt.putInt("LeapCd", leapCooldown);
		if (temporarilySuspendedTypeId != null) {
			nbt.putString(
					"TemporarilySuspendedPowerType",
					temporarilySuspendedTypeId.toString());
		}
		return nbt;
	}

	@Override
	public void deserializeNBT(HolderLookup.Provider provider, CompoundTag nbt) {
		super.deserializeNBT(provider, nbt);
		this.curPowerType = Optional.empty();
		if (nbt.contains("PowerType", net.minecraft.nbt.Tag.TAG_STRING)) {
			try {
				ResourceLocation powerTypeId = ResourceLocation.parse(
						nbt.getString("PowerType"));
				if (LEGACY_PILLAR_MAN_ID.equals(powerTypeId)) {
					powerTypeId = PILLAR_MAN_ID;
				}
				PlayerPowerType<?> powerType =
						JojoRegistries.PLAYER_POWER_TYPES_REG.get(powerTypeId);
				this.curPowerType = Optional.ofNullable(powerType);
			}
			catch (RuntimeException error) {
				JojoMod.getLogger().warn(
						"Ignoring invalid PlayerPower ID for {}",
						user.getScoreboardName());
			}
		}
		leapCooldown = nbt.getInt("LeapCd");
		temporarilySuspendedData = null;
		temporarilySuspendedTypeId = null;
		if (nbt.contains(
				"TemporarilySuspendedPowerType",
				net.minecraft.nbt.Tag.TAG_STRING)) {
			try {
				temporarilySuspendedTypeId =
						ResourceLocation.parse(nbt.getString(
								"TemporarilySuspendedPowerType"));
			}
			catch (RuntimeException error) {
				JojoMod.getLogger().warn(
						"Ignoring invalid suspended PlayerPower ID for {}",
						user.getScoreboardName());
			}
		}
	}
	
	
	@Nullable
	public static PlayerPower get(LivingEntity entity) {
		return PowerClass.PLAYER_POWER.get(entity);
	}
	
	public static Optional<PlayerPower> getOptional(LivingEntity entity) {
		return PowerClass.PLAYER_POWER.getOptional(entity);
	}

	public static <T extends PlayerPowerType<D>, D extends PlayerPowerData> Optional<D> getPowerData(LivingEntity user, Supplier<T> specificType) {
		PlayerPower playerPower = get(user);
		return playerPower != null ? playerPower.getCurTypeData(specificType) : Optional.empty();
	}

}
