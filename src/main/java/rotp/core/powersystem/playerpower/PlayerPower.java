package rotp.core.powersystem.playerpower;

import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.function.ToDoubleBiFunction;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.playerpower.PlayerPowerDelegations;
import rotp.core.api.playerpower.PlayerPowerTransitions;
import rotp.core.api.playerpower.PlayerPowerTransitions.SlotSnapshot;
import rotp.core.api.power.NativeGift;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.client.ClientProxy;
import rotp.core.command.commands.JojoControlsCommand;
import rotp.core.core.JojoMod;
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
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.playerpower.packet.ClChoosePlayerPowerPacket;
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

/**
 * The powers an entity has beside its Stand: Hamon, vampirism and the like, any number at once, each with its own data. One
 * of them is the main one, the one last got or last chosen; what is asked here without naming a type is asked of it. The
 * code of one certain power gets that power's view instead ({@link #heldPower}, AbilityId#userPower).
 */
public class PlayerPower extends Power<PlayerPower> {
	private HeldPowers held = HeldPowers.NONE;
	// made when first asked for: most entities never hold a power
	@Nullable private Map<PlayerPowerType<?>, HeldPlayerPower> heldViews;
	private int leapCooldown;
	private boolean reversibleExchangeInProgress;
	private boolean clientsToldInExchange;
	/** On the server how many choices of the user's client ({@link #choosePower}) it has heard, on that client how many it made. */
	private int choices;

	public PlayerPower(LivingEntity user) {
		super(user);
	}

	/** The type of the main one, null while none is held; of a view its own type, null once that is taken away. Both sides. */
	@Override
	public PlayerPowerType<?> getPowerType() {
		return held.main();
	}

	/** Whether any is held. Both sides. */
	@Override
	public boolean hasPower() {
		return held.main() != null;
	}

	/**
	 * The power attached to the entity, which {@link #get} answers; this itself, unless this is the view of one held type
	 * ({@link #heldPower}). Both sides, never null.
	 */
	public PlayerPower root() {
		return this;
	}

	/** Whether the entity holds this type; false for null. Both sides. */
	public boolean holds(@Nullable PlayerPowerType<?> type) {
		return held.has(type);
	}

	/** {@link #holds(PlayerPowerType)} for a registry entry. Both sides. */
	public final boolean holds(Supplier<? extends PlayerPowerType<?>> type) {
		return type != null && holds(type.get());
	}

	/** The types the entity holds in the order it got them, unmodifiable and never null. Both sides. */
	public List<PlayerPowerType<?>> heldTypes() {
		return held.types();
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
		PlayerPowerType<?> type = heldType(typeId);
		return type != null ? heldPower(type) : this;
	}

	@Nullable
	private PlayerPowerType<?> heldType(@Nullable ResourceLocation typeId) {
		for (PlayerPowerType<?> type : heldTypes()) {
			if (type.getId().equals(typeId)) {
				return type;
			}
		}
		return null;
	}

	@Override
	protected Power<?> asHeld(@Nullable PowerType type) {
		PlayerPower view = type instanceof PlayerPowerType<?> playerPowerType ? heldPower(playerPowerType) : null;
		return view != null ? view : this;
	}

	/** The view that answers for {@link #getPowerType}: of the root the main one's, of a view itself; null without a type. */
	@Nullable
	PlayerPower own() {
		return heldPower(held.main());
	}

	private PlayerPowerData dataOf(PlayerPowerType<?> type) {
		return (PlayerPowerData) getPowerTypeData(type);
	}

	/** Every change of what is held goes through here. */
	private void setHeld(HeldPowers next) {
		HeldPowers before = held;
		held = next;
		cachedMovesThisTick = false;
		if (heldViews != null) {
			heldViews.forEach((type, view) -> {
				view.cachedMovesThisTick = false;
				if (!before.has(type)) {
					view.moveset = null;
				}
			});
		}
		PlayerPower main = own();
		_curAvailableMoves = main != null ? main._curAvailableMoves : new AvailableAbilities();
	}

	private void sendHeld() {
		clientsToldInExchange |= reversibleExchangeInProgress;
		PacketDistributor.sendToPlayersTrackingEntityAndSelf(user, new TrPowerTypePacket(user.getId(), held, choices));
	}

	private void sendData(PlayerPowerData data) {
		data.syncToAllTracking(user);
		if (user instanceof ServerPlayer player) {
			data.syncToPlayer(player);
		}
	}


	// giving, taking, choosing

	/** Whether this type can be given: it is one, and not held yet. Whatever else is held does not matter. Both sides. */
	public boolean canGetPower(PlayerPowerType<?> type) {
		return type != null && !holds(type);
	}

	/**
	 * Gives a type beside the held ones and makes it the main one, on the logical server.
	 *
	 * @return false, with nothing changed, on a client and where {@link #canGetPower} says no
	 */
	public boolean trySetPowerType(PlayerPowerType<?> type) {
		if (user.level().isClientSide() || !canGetPower(type)) {
			return false;
		}
		setPowerType(type);
		return true;
	}

	/**
	 * Gives a type beside the held ones and makes it the main one; one that is held already only becomes the main one. Null
	 * takes every held one away: {@link #takePower} takes a single one, {@link #replacePower} lets one become another.
	 */
	public void setPowerType(@Nullable PlayerPowerType<?> type) {
		if (reversibleExchangeInProgress) {
			throw new IllegalStateException("PlayerPower cannot change type from an exchange callback");
		}
		if (user.level().isClientSide()) {
			applyTrackedHeld(type == null ? HeldPowers.NONE : holds(type) ? held.choosing(type) : held.with(type, true));
		}
		else if (type == null) {
			take(HeldPowers.NONE);
		}
		else if (holds(type)) {
			choosePower(type);
			refreshMoveset();
			sendData(dataOf(type));
		}
		else {
			give(type, held.with(type, true), null);
		}
	}

	/**
	 * Gives a type beside the held ones and leaves the main one as it is; the first one an entity gets is the main one. For
	 * a power that brings another along. Allowed from {@link PlayerPowerData}'s callbacks, those of a reversible exchange too.
	 *
	 * @return false, with nothing changed, on a client and where {@link #canGetPower} says no
	 */
	public boolean givePower(PlayerPowerType<?> type) {
		if (user.level().isClientSide() || !canGetPower(type)) {
			return false;
		}
		give(type, held.with(type, false), null);
		return true;
	}

	/**
	 * Takes one type away and leaves the others. Allowed where {@link #givePower} is.
	 *
	 * @return false, with nothing changed, on a client and when it is not held
	 */
	public boolean takePower(PlayerPowerType<?> type) {
		if (user.level().isClientSide() || !holds(type)) {
			return false;
		}
		take(held.without(type));
		return true;
	}

	/**
	 * Lets one held type become another: the new one takes its place, is the main one, and gets the old type and its data in
	 * {@link PlayerPowerData#onPowerGiven}. The others stay.
	 *
	 * @return false, with nothing changed, on a client, when {@code old} is not held and when {@code replacement} is
	 */
	public boolean replacePower(PlayerPowerType<?> old, PlayerPowerType<?> replacement) {
		if (user.level().isClientSide() || !holds(old) || !canGetPower(replacement)) {
			return false;
		}
		give(replacement, held.replacing(old, replacement), old);
		return true;
	}

	/**
	 * Makes a held type the main one. On the server for everybody; on the client of the entity itself at once there, and the
	 * server is told.
	 *
	 * @return false, with nothing changed, when it is not held
	 */
	public boolean choosePower(PlayerPowerType<?> type) {
		if (!holds(type)) {
			return false;
		}
		PlayerPowerType<?> before = held.main();
		if (type != before) {
			setHeld(held.choosing(type));
			if (!user.level().isClientSide()) {
				sendHeld();
			}
			else if (user == ClientProxy.getClientPlayer()) {
				tellChoice(before);
			}
		}
		return true;
	}

	/**
	 * What the user's own client has chosen. It shows its choice already and hears nothing back, or an older answer would
	 * undo a quicker second choice; only when it chose from another state than the server's it is told the whole.
	 */
	@ApiStatus.Internal
	public void chosenByClient(ResourceLocation before, ResourceLocation chosen) {
		choices++;
		PlayerPowerType<?> type = heldType(chosen);
		boolean inStep = type != null && held.main().getId().equals(before);
		if (type != null) {
			setHeld(held.choosing(type));
		}
		if (inStep) {
			PacketDistributor.sendToPlayersTrackingEntity(user, new TrPowerTypePacket(user.getId(), held, choices));
		}
		else {
			sendHeld();
		}
	}

	private void give(PlayerPowerType<?> type, HeldPowers next, @Nullable PlayerPowerType<?> replaced) {
		PlayerPowerData oldData = replaced != null ? dataOf(replaced) : null;
		// a save may still hold what an earlier time with this power left
		powerData.remove(type.getId());
		setHeld(next);
		sendHeld();
		announce(type);
		try {
			if (oldData != null) {
				oldData.onPowerCleared(this, type);
			}
			PlayerPowerData data = dataOf(type);
			data.onPowerGiven(asHeld(type), replaced, oldData);
			if (holds(type)) {
				sendData(data);
			}
		}
		finally {
			if (replaced != null) {
				powerData.remove(replaced.getId());
			}
		}
		for (PlayerPowerType<?> other : heldTypes()) {
			PlayerPower view = heldPower(other);
			if (other != type && view != null) {
				other.onOtherPowerGiven(view, type);
			}
		}
	}

	private void announce(PlayerPowerType<?> type) {
		if (user instanceof ServerPlayer player) {
			JojoControlsCommand.sendPowerControlsHint(player);
			ModCriteriaTriggers.triggerGetPower(player, asHeld(type));
		}
	}

	private void take(HeldPowers next) {
		List<PlayerPowerType<?>> gone = held.types().stream().filter(type -> !next.has(type)).toList();
		if (gone.isEmpty()) {
			held = next;
			return;
		}
		Map<PlayerPowerType<?>, PlayerPowerData> goneData = new LinkedHashMap<>();
		gone.forEach(type -> goneData.put(type, dataOf(type)));
		setHeld(next);
		sendHeld();
		goneData.forEach((type, data) -> {
			try {
				data.onPowerCleared(this, null);
			}
			finally {
				if (!holds(type)) {
					powerData.remove(type.getId());
				}
			}
		});
	}

	/**
	 * The server has named what is held, on a client. The user's own client may keep another main one and tells the server
	 * then ({@link HeldPowers#named}).
	 *
	 * @param choicesHeard how many choices of the user's client the server had heard by then
	 * @param barOpen      this client is the user's, with the bar of the main one open
	 */
	@ApiStatus.Internal
	public void heldNamedByServer(HeldPowers named, int choicesHeard, boolean barOpen) {
		boolean outdated = choicesHeard < choices;
		choices = Math.max(choices, choicesHeard);
		HeldPowers next = held.named(named, outdated, barOpen);
		applyTrackedHeld(next);
		if (!outdated && next.main() != named.main()) {
			tellChoice(named.main());
		}
	}

	private void tellChoice(PlayerPowerType<?> before) {
		choices++;
		tellServer(new ClChoosePlayerPowerPacket(before.getId(), held.main().getId()));
	}

	/** From the user's own client. */
	protected void tellServer(ClChoosePlayerPowerPacket choice) {
		PacketDistributor.sendToServer(choice);
	}

	/** What the server says is held; also a client's own guess. */
	@ApiStatus.Internal
	public void applyTrackedHeld(HeldPowers next) {
		if (!user.level().isClientSide()) {
			return;
		}
		for (PlayerPowerType<?> type : held.types()) {
			if (!next.has(type)) {
				powerData.remove(type.getId());
			}
		}
		setHeld(next);
	}


	// ticking

	@Override
	public void tick() {
		forgetAvailableMoves();
		super.tick();
		// Frozen in stopped time: energy, blood and cooldowns wait, as 1.16 skipped the user's tick.
		if (isPausedInStoppedTime()) {
			return;
		}
		if (leapCooldown > 0) {
			leapCooldown = Math.max(leapCooldown - cooldownSteps, 0);
		}
		resyncScaledCooldowns();
	}

	@Override
	protected void tickPowerData() {
		for (PlayerPowerType<?> type : heldTypes()) {
			// one power's tick may take another away
			PlayerPower view = heldPower(type);
			if (view != null) {
				dataOf(type).tick(view);
			}
		}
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
	 * PlayerPowerData its ability cooldowns, in its tick ({@link #cooldownSteps(Power)}).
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
	private void resyncScaledCooldowns() {
		boolean scaled = cooldownClock != null && cooldownClock.rate() != 1.0F;
		if (user.level().isClientSide() || serverPlayerUser.isEmpty() || !scaled && !cooldownsScaled) {
			return;
		}
		if (scaled != cooldownsScaled || user.tickCount % 10 == 0) {
			ServerPlayer player = serverPlayerUser.get();
			heldTypes().forEach(type -> dataOf(type).syncCooldownsAtRate(player));
			syncLeapCooldown();
		}
		cooldownsScaled = scaled;
	}

	/** 1.16 resetCooldowns had one tracker for the whole power, so every held type's go. Server. */
	public void resetAbilityCooldowns() {
		heldTypes().forEach(type -> dataOf(type).resetAbilityCooldowns(user));
	}


	// abilities

	@Override
	public Moveset getMoveset() {
		PlayerPower own = own();
		return own == null ? Moveset.empty() : own == this ? super.getMoveset() : own.getMoveset();
	}

	@Override
	public AvailableAbilities updateAvailableMoves() {
		PlayerPower own = own();
		if (own == null || own == this) {
			return super.updateAvailableMoves();
		}
		if (!cachedMovesThisTick) {
			cachedMovesThisTick = true;
			own.cachedMovesThisTick = false;
		}
		return own.updateAvailableMoves();
	}

	/** Of every held type, though only the main one's are the answer. */
	@Override
	public AvailableAbilities recomputeAvailableMoves() {
		forgetAvailableMoves();
		return updateAvailableMoves();
	}

	private void forgetAvailableMoves() {
		cachedMovesThisTick = false;
		if (heldViews != null) {
			heldViews.values().forEach(view -> view.cachedMovesThisTick = false);
		}
	}

	@Override
	public void afterConfigApply() {
		refreshMoveset();
	}

	/** Lets the moveset of every held type be built anew when it is next asked for. */
	@Override
	public void refreshMoveset() {
		if (heldViews != null) {
			heldViews.values().forEach(view -> {
				view.moveset = null;
				view.cachedMovesThisTick = false;
			});
		}
	}

	/** The ability of this name in the main one's moveset, else in another held one's; of a view in its own alone. */
	@Override
	@Nullable
	public Ability getAbility(String name) {
		Ability ability = findAbility(name);
		return ability != null ? ability : super.getAbility(name);
	}

	@Override
	public boolean isAbilityUnlocked(String abilityName) {
		Ability ability = findAbility(abilityName);
		return ability != null && ability.isAbilityUnlocked(ofType(ability.getAbilityId().powerTypeId()));
	}

	@Nullable
	private Ability findAbility(@Nullable String name) {
		if (name == null) {
			return null;
		}
		Ability own = getMoveset().getAbility(name);
		if (own != null || root() != this) {
			return own;
		}
		for (PlayerPowerType<?> type : heldTypes()) {
			Ability other = heldPower(type).getMoveset().getAbility(name);
			if (other != null) {
				return other;
			}
		}
		return null;
	}

	@Override
	@Nullable
	public PowerData getDataForPowerType(@Nullable ResourceLocation powerTypeId) {
		PlayerPowerType<?> type = heldType(powerTypeId);
		return type != null ? getPowerTypeData(type) : null;
	}

	/** The data of this type if it is held, whether or not it is the main one. Both sides. */
	@SuppressWarnings("unchecked")
	public <T extends PlayerPowerType<D>, D extends PlayerPowerData> Optional<D> getCurTypeData(Supplier<T> heldType) {
		T type = heldType != null ? heldType.get() : null;
		return holds(type) ? Optional.of((D) getPowerTypeData(type)) : Optional.empty();
	}

	/** The strongest level at which a held type gives its holder this gift now, 0 for none (NativeGifts.level). Server. */
	@ApiStatus.Internal
	public int nativeGiftLevel(NativeGift gift) {
		int highest = 0;
		for (PlayerPowerType<?> type : heldTypes()) {
			PlayerPowerData data = dataOf(type);
			if (!data.passiveEffectsWithdrawn) {
				highest = Math.max(highest, data.nativeGiftLevel(user, gift));
			}
		}
		return highest;
	}

	/** After {@link #onPlayerCloneData}, on the new body. Server. */
	@ApiStatus.Internal
	public void onNewBody() {
		heldTypes().forEach(type -> dataOf(type).onNewBody(user));
	}

	/** What the Resolve of a Stand user who hurts this one is multiplied by: the highest any held type gives. */
	public float getTargetResolveMultiplier(
			StandPower attackingStand) {
		return attackingStand != null
				? highestOfHeld((type, power) -> targetResolveMultiplier(type, power, attackingStand))
				: 1.0F;
	}

	/** What the maximum stamina of the user's Stand is multiplied by: the highest any held type gives, 1 with none. */
	public float getStandMaxStaminaFactor(StandPower standPower) {
		return highestOfHeld((type, power) -> type.getStandMaxStaminaFactor(power, standPower));
	}

	/** What the stamina the user's Stand gets back is multiplied by: the highest any held type gives, 1 with none. */
	public float getStandStaminaRegenFactor(StandPower standPower) {
		return highestOfHeld((type, power) -> type.getStandStaminaRegenFactor(power, standPower));
	}

	private float highestOfHeld(ToDoubleBiFunction<PlayerPowerType<?>, PlayerPower> factor) {
		return (float) heldTypes().stream()
				.mapToDouble(type -> factor.applyAsDouble(type, heldPower(type)))
				.max().orElse(1.0D);
	}

	private float targetResolveMultiplier(PlayerPowerType<?> current, PlayerPower power, StandPower attackingStand) {
		try {
			float multiplier = current.getTargetResolveMultiplier(power, attackingStand);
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


	// leaping: the main one's, of a view its own type's, with one cooldown for all

	/**
	 * The one of the held powers whose leap a user makes with the bar of any of them open: the strongest leap there is
	 * energy for, of two equally strong ones the cheaper. With the energy for none the strongest, whose {@link #canLeap} is
	 * false then. Null while no held power has a leap. The view it answers with pays for the leap and starts its own
	 * cooldown ({@link #onLeap}). Both sides.
	 */
	@Nullable
	public PlayerPower leapingPower() {
		PlayerPower leaping = null;
		for (PlayerPowerType<?> type : heldTypes()) {
			PlayerPower power = heldPower(type);
			if (power.isLeapUnlocked() && (leaping == null || power.leapsBefore(leaping))) {
				leaping = power;
			}
		}
		return leaping;
	}

	private boolean leapsBefore(PlayerPower other) {
		boolean hasEnergy = hasLeapEnergy();
		if (hasEnergy != other.hasLeapEnergy()) {
			return hasEnergy;
		}
		int stronger = Float.compare(leapStrength(), other.leapStrength());
		return stronger != 0 ? stronger > 0
				: getPowerType().getLeapEnergyCost(this) < other.getPowerType().getLeapEnergyCost(other);
	}

	private boolean hasLeapEnergy() {
		PlayerPowerType<?> powerType = getPowerType();
		return powerType != null && powerType.hasLeapEnergy(this, powerType.getLeapEnergyCost(this));
	}

	public boolean isLeapUnlocked() {
		PlayerPowerType<?> powerType = getPowerType();
		return powerType != null && powerType.isLeapUnlocked(this);
	}

	public boolean canLeap() {
		return getLeapCooldown() <= 0 && isLeapUnlocked() && hasLeapEnergy()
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

	/**
	 * The strongest leap the entity's held types have, the main one or not, ready or not; 0 without any. A fall is softened
	 * by it. Both sides.
	 */
	public float strongestLeapStrength() {
		float strongest = 0.0F;
		for (PlayerPowerType<?> type : heldTypes()) {
			PlayerPower power = heldPower(type);
			if (power.isLeapUnlocked()) {
				strongest = Math.max(strongest, power.leapStrength());
			}
		}
		return strongest;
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


	// reversible exchanges (PlayerPowerTransitions)

	/** The archive of {@link #getPowerType}, of a view its own type's. */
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
				defaults.onInit(asHeld(type));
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
		PlayerPowerType<?> previousType = heldType(expectedCurrent);
		if (expectedCurrent != null && previousType == null
				|| archivedData == null && previousType == replacementType
				|| replacementType != null && (PlayerPowerType.fromId(replacementType.getId()) != replacementType
						|| replacementType != previousType && holds(replacementType))) {
			return Optional.empty();
		}

		Map<ResourceLocation, Either<PowerData, CompoundTag>> previousEntries = powerData;
		HeldPowers previousHeld = held;
		float previousHealth = user.getHealth();
		SlotSnapshot displaced = SlotSnapshot.empty();
		PlayerPowerData previousData = null;
		PlayerPowerData replacementData = null;
		boolean detachedPrevious = false;
		boolean attachedReplacement = false;
		TrPowerDataPacket trackingData = null;
		TrPowerDataPacket ownerData = null;
		reversibleExchangeInProgress = true;
		clientsToldInExchange = false;
		try {
			// Keep lazy entry decoding and new slot construction isolated from the original storage.
			powerData = new HashMap<>(previousEntries);
			if (previousType != null) {
				Either<PowerData, CompoundTag> stored = previousEntries.get(expectedCurrent);
				if (stored != null) {
					stored.ifRight(nbt -> powerData.put(expectedCurrent, Either.right(nbt.copy())));
				}
				previousData = dataOf(previousType);
				displaced = SlotSnapshot.of(expectedCurrent, previousData.serializeNBT(user.registryAccess()));
			}
			if (replacementType != null) {
				replacementData = Objects.requireNonNull(replacementType.newDataInstance(), "replacement data");
				if (replacementData.getPowerType() != replacementType) {
					throw new IllegalStateException("Replacement data does not belong to " + replacementType.getId());
				}
				if (archivedData != null) {
					replacementData.deserializeNBT(user.registryAccess(), archivedData);
				}
				if (replacementType == previousType) {
					replacementData.keepWhatClientTold(previousData);
				}
			}
			if (previousData != null) {
				detachedPrevious = true;
				previousData.onReversiblePowerDetached(heldPower(previousType), replacementType);
				powerData.remove(expectedCurrent);
			}
			setHeld(exchanged(previousType, replacementType));
			refreshMoveset();
			if (replacementData != null) {
				powerData.put(replacementType.getId(), Either.left(replacementData));
				if (archivedData == null) {
					replacementData.onInit(heldPower(replacementType));
				}
				attachedReplacement = true;
				replacementData.onReversiblePowerAttached(heldPower(replacementType), previousType);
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
				recoverExchange(failure, () -> attemptedData.onReversiblePowerDetached(
						(PlayerPower) asHeld(replacementType), previousType));
			}
			powerData = previousEntries;
			setHeld(previousHeld);
			if (detachedPrevious) {
				PlayerPowerData restoreData = previousData;
				CompoundTag restoreNbt = displaced.power().orElseThrow().powerDataNbt();
				recoverExchange(failure, () -> restoreData.deserializeNBT(user.registryAccess(), restoreNbt));
				recoverExchange(failure, () -> restoreData.onReversiblePowerAttached(heldPower(previousType), replacementType));
			}
			recoverExchange(failure, () -> user.setHealth(previousHealth));
			if (clientsToldInExchange) {
				recoverExchange(failure, () -> {
					sendHeld();
					heldTypes().forEach(type -> sendData(dataOf(type)));
				});
			}
			JojoMod.getLogger().error("Failed to exchange PlayerPower {} -> {} for {}",
					expectedCurrent, replacementType != null ? replacementType.getId() : null, user.getScoreboardName(), failure);
			return Optional.empty();
		}
		finally {
			reversibleExchangeInProgress = false;
		}

		sendHeld();
		if (trackingData != null) {
			PacketDistributor.sendToPlayersTrackingEntity(user, trackingData);
		}
		if (ownerData != null) {
			PacketDistributor.sendToPlayer(serverPlayerUser.orElseThrow(), ownerData);
		}
		return Optional.of(displaced);
	}

	// the main one stays, unless it is the one that goes
	private HeldPowers exchanged(@Nullable PlayerPowerType<?> previous, @Nullable PlayerPowerType<?> next) {
		if (previous == null) {
			return next != null ? held.with(next, true) : held;
		}
		if (next == null) {
			return held.without(previous);
		}
		PlayerPowerType<?> main = held.main();
		HeldPowers changed = held.replacing(previous, next);
		return main == previous ? changed : changed.choosing(main);
	}

	private boolean canExchangeReversibly() {
		PlayerPower root = root();
		return user.level() instanceof ServerLevel level && level.getServer().isSameThread()
				&& root.held.temporary() == null && !root.reversibleExchangeInProgress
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

	static void addSuppressedIfDistinct(
			Throwable failure, Throwable secondary) {
		if (secondary != failure) {
			failure.addSuppressed(secondary);
		}
	}


	// temporary conversions (PlayerPowerTransitions)

	/** The held type that is there for a while only, or null. Both sides. */
	@Nullable
	public PlayerPowerType<?> getTemporaryType() {
		return held.temporary();
	}

	/** While a temporary type is held: the main one of the moment it came, unless that has been taken since. Both sides. */
	@Nullable
	public PlayerPowerType<?> getRetainedTemporaryType() {
		return held.beforeTemporary();
	}

	/**
	 * Gives a type for a while, beside the held ones and as the main one. Addons should call this through
	 * PlayerPowerTransitions.
	 *
	 * @return false, with nothing changed, on a client, where nothing is held, where this type is held already, and while
	 *         another temporary one is there
	 */
	@ApiStatus.Internal
	public boolean beginTemporaryTransition(
			PlayerPowerType<?> temporaryType) {
		if (user.level().isClientSide() || !hasPower() || !canGetPower(temporaryType)
				|| held.temporary() != null || reversibleExchangeInProgress) {
			return false;
		}
		HeldPowers before = held;
		powerData.remove(temporaryType.getId());
		try {
			setHeld(before.withTemporary(temporaryType));
			dataOf(temporaryType).onPowerGiven(heldPower(temporaryType), null, null);
		}
		catch (RuntimeException | Error error) {
			recoverExchange(error, () -> dataOf(temporaryType).onTemporaryPowerEnded(this, this, before.main()));
			powerData.remove(temporaryType.getId());
			setHeld(before);
			JojoMod.getLogger().error(
					"Failed to install temporary PlayerPower {} for {}",
					temporaryType.getId(),
					user.getScoreboardName(),
					error);
			return false;
		}
		sendHeld();
		announce(temporaryType);
		sendData(dataOf(temporaryType));
		return true;
	}

	/** Takes the temporary type away again, without the callbacks of a power that is lost. The others were never touched. */
	@ApiStatus.Internal
	public boolean endTemporaryTransition() {
		PlayerPowerType<?> temporaryType = held.temporary();
		if (user.level().isClientSide() || temporaryType == null || reversibleExchangeInProgress
				|| !cleanUpTemporary(temporaryType, this, this, held.beforeTemporary())) {
			return false;
		}
		setHeld(held.without(temporaryType));
		powerData.remove(temporaryType.getId());
		sendHeld();
		return true;
	}

	/**
	 * After the death of a user with a temporary type: the new body gets every other type the old one still held, as it was,
	 * whatever a death would have done to them. {@code restoredDataNbt} is the data for {@code restoredType}, if that is one of
	 * them. Neither the callbacks of a power that is got nor those of one that is lost run.
	 */
	@ApiStatus.Internal
	public boolean restoreTemporaryTypeData(
			PlayerPowerType<?> restoredType,
			CompoundTag restoredDataNbt,
			int deathTimeLeapCooldown,
			PlayerPower temporarySource,
			@Nullable PlayerPowerType<?> temporaryType) {
		if (restoredType == null || restoredDataNbt == null || temporarySource == null || temporaryType == null
				|| user.level().isClientSide()) {
			return false;
		}
		PlayerPower source = temporarySource.root();
		if (source == this) {
			return temporaryType == held.temporary() && endTemporaryTransition();
		}
		if (reversibleExchangeInProgress || source.reversibleExchangeInProgress || !source.holds(temporaryType)) {
			return false;
		}

		Map<PlayerPowerType<?>, PlayerPowerData> restored = new LinkedHashMap<>();
		try {
			for (PlayerPowerType<?> type : source.heldTypes()) {
				if (type != temporaryType) {
					PlayerPowerData data = type.newDataInstance();
					data.onInit(this);
					data.deserializeNBT(user.registryAccess(), type == restoredType ? restoredDataNbt.copy()
							: source.dataOf(type).serializeNBT(user.registryAccess()));
					restored.put(type, data);
				}
			}
		}
		catch (RuntimeException | Error error) {
			JojoMod.getLogger().error(
					"Failed to stage the PlayerPowers of {} after their temporary {}",
					user.getScoreboardName(),
					temporaryType.getId(),
					error);
			return false;
		}
		if (!cleanUpTemporary(temporaryType, source, this, restoredType)) {
			return false;
		}

		powerData.remove(temporaryType.getId());
		restored.forEach((type, data) -> powerData.put(type.getId(), Either.left(data)));
		setHeld(source.held.without(temporaryType));
		refreshMoveset();
		leapCooldown = Math.max(deathTimeLeapCooldown, 0);
		restored.forEach((type, data) -> {
			try {
				data.onTemporaryPowerRestored(heldPower(type), temporaryType);
			}
			catch (RuntimeException | Error error) {
				JojoMod.getLogger().error(
						"Failed to refresh retained PlayerPower {} for {}",
						type.getId(),
						user.getScoreboardName(),
						error);
			}
		});
		sendHeld();
		restored.values().forEach(this::sendData);
		syncLeapCooldown();
		return true;
	}

	private static boolean cleanUpTemporary(PlayerPowerType<?> temporaryType, PlayerPower source, PlayerPower target,
			@Nullable PlayerPowerType<?> restoredType) {
		try {
			source.dataOf(temporaryType).onTemporaryPowerEnded(source, target, restoredType);
			return true;
		}
		catch (RuntimeException | Error error) {
			JojoMod.getLogger().error(
					"Failed to clean up temporary PlayerPower {} of {}",
					temporaryType.getId(),
					source.user.getScoreboardName(),
					error);
			return false;
		}
	}

	@ApiStatus.Internal
	public Optional<CompoundTag> serializeRetainedTemporaryData(
			PlayerPowerType<?> retainedType) {
		return retainedType != null && retainedType == held.beforeTemporary()
				? Optional.of(dataOf(retainedType).serializeNBT(user.registryAccess()))
				: Optional.empty();
	}

	/** Whether the temporary type stands in for this one's moves (PlayerPowerDelegations). */
	public boolean isDelegating(
			@Nullable PlayerPowerType<?> retainedType) {
		return retainedType != null && retainedType == held.beforeTemporary()
				&& PlayerPowerDelegations.delegates(
						this, held.temporary(), retainedType);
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


	// syncing, copying, saving

	@Override
	public PowerClass<PlayerPower> getPowerClass() {
		return PowerClass.PLAYER_POWER;
	}

	/**
	 * @deprecated Does nothing and is called by nobody, kept for add-ons built against it. Energy is kept in the PowerData
	 * subclasses: HamonData#addEnergy, VampirismData#addBlood, ZombieData#addEnergy, PillarmanData#addEnergy.
	 */
	@Deprecated
	public void addEnergy(float energy) {}

	@Override
	public void syncToPlayer(ServerPlayer player) {
		PacketDistributor.sendToPlayer(player, new TrPowerTypePacket(user.getId(), held, choices));
		heldTypes().forEach(type -> dataOf(type).syncToPlayer(player));
		PacketDistributor.sendToPlayer(player,
				new TrPlayerPowerLeapCooldownPacket(user.getId(), leapCooldown));
	}

	@Override
	public void syncToTracking(ServerPlayer player) {
		PacketDistributor.sendToPlayer(player, new TrPowerTypePacket(user.getId(), held, choices));
		heldTypes().forEach(type -> dataOf(type).syncToTracking(user, player));
	}

	/** After a death each type is asked for itself, all before any goes: {@link #holds} still answers for the whole. */
	@Override
	public void onPlayerCloneData(PlayerPower newEntityData, boolean wasDeath) {
		HeldPowers kept = held.keeping(type -> !wasDeath || type.keepOnDeath(heldPower(type)));
		super.onPlayerCloneData(newEntityData, wasDeath);
		for (PlayerPowerType<?> type : held.types()) {
			if (!kept.has(type)) {
				newEntityData.powerData.remove(type.getId());
			}
		}
		newEntityData.setHeld(kept);
		newEntityData.refreshMoveset();
		newEntityData.leapCooldown = kept.main() != null ? leapCooldown : 0;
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

	@Override
	public CompoundTag serializeNBT(HolderLookup.Provider provider) {
		CompoundTag nbt = super.serializeNBT(provider);
		held.save(nbt);
		nbt.putInt("LeapCd", leapCooldown);
		return nbt;
	}

	@Override
	public void deserializeNBT(HolderLookup.Provider provider, CompoundTag nbt) {
		// a rewind makes the power of a player anew, while their client goes on with its own
		PlayerPower before = getOptional(user).orElse(this);
		Map<PlayerPowerType<?>, PlayerPowerData> dataBefore = before.dataInUse();
		super.deserializeNBT(provider, nbt);
		setHeld(HeldPowers.load(nbt, user.getScoreboardName()));
		refreshMoveset();
		leapCooldown = nbt.getInt("LeapCd");
		choices = Math.max(choices, before.choices);
		dataBefore.forEach((type, data) -> {
			if (holds(type)) {
				dataOf(type).keepWhatClientTold(data);
			}
		});
		dataBefore.keySet().removeIf(this::holds);
		takeOffBody(dataBefore);
	}

	/**
	 * For whoever drops this whole power because the user's body is put back to a moment before it had one: no load comes that
	 * would take the modifiers of the held types off the body ({@link PlayerPowerData#onBodyPutBack}). To be called before the
	 * drop; a second call does nothing more. Server; does nothing on a client.
	 */
	@ApiStatus.Internal
	public void onBodyPutBack() {
		takeOffBody(dataInUse());
	}

	private void takeOffBody(Map<PlayerPowerType<?>, PlayerPowerData> dropped) {
		if (!user.level().isClientSide()) {
			dropped.values().forEach(data -> data.onBodyPutBack(user));
		}
	}

	/** Of the held types, those whose data has been asked for since the load: the others have done nothing to the body yet. */
	private Map<PlayerPowerType<?>, PlayerPowerData> dataInUse() {
		Map<PlayerPowerType<?>, PlayerPowerData> inUse = new LinkedHashMap<>();
		for (PlayerPowerType<?> type : heldTypes()) {
			Either<PowerData, CompoundTag> stored = powerData.get(type.getId());
			if (stored != null) {
				stored.ifLeft(data -> inUse.put(type, (PlayerPowerData) data));
			}
		}
		return inUse;
	}

	/** Addons should call this through PlayerPowerTransitions. */
	@ApiStatus.Internal
	public static List<PlayerPowerTransitions.Snapshot> savedPowers(CompoundTag saved) {
		HeldPowers held = HeldPowers.load(saved, "a save");
		CompoundTag data = saved.getCompound(POWERS_DATA_KEY);
		return held.types().stream()
				.filter(type -> type != held.temporary())
				.sorted(Comparator.comparing(type -> type != held.main()))
				.map(type -> new PlayerPowerTransitions.Snapshot(type.getId(), data.getCompound(type.getId().toString())))
				.toList();
	}


	/** The entity's power, which holds all its types; null when it never had one. Both sides. */
	@Nullable
	public static PlayerPower get(LivingEntity entity) {
		return PowerClass.PLAYER_POWER.get(entity);
	}

	public static Optional<PlayerPower> getOptional(LivingEntity entity) {
		return PowerClass.PLAYER_POWER.getOptional(entity);
	}

	/** The data of this type if the entity holds it, whatever else it holds. Both sides. */
	public static <T extends PlayerPowerType<D>, D extends PlayerPowerData> Optional<D> getPowerData(LivingEntity user, Supplier<T> specificType) {
		PlayerPower playerPower = get(user);
		return playerPower != null ? playerPower.getCurTypeData(specificType) : Optional.empty();
	}

}
