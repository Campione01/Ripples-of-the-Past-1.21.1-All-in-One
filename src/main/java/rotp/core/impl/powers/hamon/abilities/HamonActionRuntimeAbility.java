package rotp.core.impl.powers.hamon.abilities;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerData;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.mechanics.JojoDefinitions;
import rotp.core.util.functions.JojoModUtil;
import rotp.core.api.hamon.UndeadHamonBurn;
import rotp.core.api.hamon.UndeadHamonBurn.Limb;
import rotp.core.api.hamon.UndeadHamonBurn.Weight;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.sunburst.SunburstState;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public class HamonActionRuntimeAbility extends EntityActionAbility {
	private float energyCost;
	private float heldTickEnergyCost;
	private float heldWalkSpeed = 1.0F;
	private int hamonCooldownTicks;
	private int hamonHoldToFireTicks;
	private boolean hamonContinueHoldingAfterFire;
	@Nullable private HamonData.HamonStat hamonStat;
	@Nullable private Supplier<? extends SoundEvent> hamonShout;
	private final Map<String, Supplier<? extends SoundEvent>> hamonTechniqueShouts = new HashMap<>();

	public HamonActionRuntimeAbility(AbilityType<?> abilityType, AbilityId abilityId,
			Function<EntityActionType, ? extends EntityActionInstance> createActionObj) {
		super(abilityType, abilityId, createActionObj);
	}

	public HamonActionRuntimeAbility hamonEnergyCost(float energyCost) {
		this.energyCost = Math.max(energyCost, 0.0F);
		return this;
	}

	public HamonActionRuntimeAbility hamonHeldTickEnergyCost(float heldTickEnergyCost) {
		this.heldTickEnergyCost = Math.max(heldTickEnergyCost, 0.0F);
		return this;
	}

	public HamonActionRuntimeAbility hamonHeldWalkSpeed(float heldWalkSpeed) {
		this.heldWalkSpeed = Math.max(heldWalkSpeed, 0.0F);
		return this;
	}

	public HamonActionRuntimeAbility hamonHoldToFire(int ticksToFire, boolean continueHolding, int windupTicks, float performTicks) {
		this.hamonHoldToFireTicks = Math.max(ticksToFire, 0);
		this.hamonContinueHoldingAfterFire = continueHolding;
		setDefaultPhaseLength(ActionPhase.WINDUP, Math.max(windupTicks, ticksToFire));
		if (continueHolding) {
			setButtonHoldPhase(ActionPhase.PERFORM);
		}
		else {
			buttonHoldingPhase = null;
			setDefaultPhaseLength(ActionPhase.PERFORM, Math.max(performTicks, 1.0F));
		}
		return this;
	}

	public HamonActionRuntimeAbility hamonCooldown(int cooldownTicks) {
		this.hamonCooldownTicks = Math.max(cooldownTicks, 0);
		return this;
	}

	public HamonActionRuntimeAbility hamonStat(HamonData.HamonStat stat) {
		this.hamonStat = stat;
		return this;
	}

	public HamonActionRuntimeAbility hamonShout(Supplier<? extends SoundEvent> shout) {
		this.hamonShout = shout;
		return this;
	}

	public HamonActionRuntimeAbility hamonTechniqueShout(String techniqueName, Supplier<? extends SoundEvent> shout) {
		if (techniqueName != null && shout != null) {
			hamonTechniqueShouts.put(techniqueName, shout);
		}
		return this;
	}

	public HamonActionRuntimeAbility hamonRuntime(float energyCost, int cooldownTicks, HamonData.HamonStat stat) {
		return hamonEnergyCost(energyCost).hamonCooldown(cooldownTicks).hamonStat(stat);
	}

	public HamonActionRuntimeAbility hamonHeldRuntime(float heldTickEnergyCost, float heldWalkSpeed) {
		setHamonHeldPerformPhase();
		return hamonHeldTickEnergyCost(heldTickEnergyCost).hamonHeldWalkSpeed(heldWalkSpeed);
	}

	protected void setHamonHeldPerformPhase() {
		setButtonHoldPhase(ActionPhase.PERFORM);
	}

	@Override
	public boolean shouldSetCooldownOnKeyPress(InputMethod inputMethod) {
		return false;
	}

	@Override
	public ConditionCheck checkSpecificConditions(Power<?> context) {
		ConditionCheck check = super.checkSpecificConditions(context);
		if (!check.isPositive()) {
			return check;
		}
		HamonData hamon = getHamonData(context);
		if (hamon == null) {
			return ConditionCheck.NEGATIVE;
		}
		LivingEntity user = context != null ? context.getUser() : null;
		if (user == null) {
			return ConditionCheck.NEGATIVE;
		}
		if (hamon.getBloodstreamEfficiency(user) <= 0.0F) {
			return ConditionCheck.createNegative("hamon_no_bloodstream");
		}
		if (JojoDefinitions.isDyingBody(user)) {
			return ConditionCheck.createNegative("dying_hamon");
		}
		if (hamon.isMeditating()) {
			return ConditionCheck.NEGATIVE;
		}
		if (isRefusedByCooldown(hamon.isAbilityOnCooldown(name()))) {
			// 1.16 PowerBaseImpl.checkRequirements: a move on cooldown is refused without a message
			return ConditionCheck.NEGATIVE;
		}
		if (!hasHamonEnergy(context, hamon)) {
			return ConditionCheck.createNegative("no_energy_hamon");
		}
		// 1.16 Action.checkHeldItems came after the energy check.
		return checkHeldItems(user);
	}

	protected boolean consumeRuntimeOnPerform(LivingEntity user) {
		Power<?> context = getUserPower(user);
		HamonData hamon = getHamonData(context);
		if (hamon == null) {
			return false;
		}
		if (hamon.isAbilityOnCooldown(name()) || !hasHamonEnergy(context, hamon)) {
			return false;
		}
		if (isCreative(context)) {
			int cooldown = getHamonCooldown(context, -1);
			if (cooldown > 0) {
				hamon.setAbilityCooldown(name(), cooldown);
				hamon.syncOnUpdate(user);
			}
			playHamonShout(user, hamon);
			return true;
		}

		boolean changed = false;
		if (energyCost > 0.0F) {
			float pointsEnergy = Math.min(energyCost, hamon.getEnergy());
			float efficiency = hamon.getActionEfficiency(energyCost, false, null, user);
			if (hamon.getHamonEnergyUsageEfficiency(energyCost, true, user) <= 0.0F) {
				return false;
			}
			changed = true;
			if (hamonStat != null) {
				hamon.hamonPointsFromAction(hamonStat, pointsEnergy * efficiency);
			}
		}

		int cooldown = getHamonCooldown(context, -1);
		if (cooldown > 0) {
			hamon.setAbilityCooldown(name(), cooldown);
			changed = true;
		}
		if (changed) {
			hamon.syncOnUpdate(user);
		}
		playHamonShout(user, hamon);
		return true;
	}

	protected void playHamonShout(LivingEntity user, HamonData hamon) {
		// a hold-to-fire technique said its line when it was pressed (HamonRuntimeActionInstance._onTick)
		if (pressShoutPlayed(user)) {
			return;
		}
		sayHamonShout(user, hamon);
	}

	private boolean pressShoutPlayed(LivingEntity user) {
		return isHamonHoldToFire()
				&& LivingComponentAction.getCurEntityAction(user) instanceof HamonRuntimeActionInstance action
				&& action.hamonAbility() == this && action.pressShoutPlayed;
	}

	private void sayHamonShout(LivingEntity user, HamonData hamon) {
		if (user.level().isClientSide()) {
			return;
		}
		// 1.16 Action#playVoiceLine: no line while sneaking, unless the technique was a SHIFT variation
		if (skipsShoutWhileSneaking(user)) {
			return;
		}
		SoundEvent shout = getHamonShout(hamon);
		if (shout != null) {
			JojoModUtil.sayVoiceLine(user, shout);
		}
	}

	// 1.16 HamonAction.getShout: the character technique's line, else the default one
	@Nullable
	protected SoundEvent getHamonShout(HamonData hamon) {
		Supplier<? extends SoundEvent> shoutSupplier = null;
		String techniqueName = hamon.getCharacterTechniqueName();
		if (!techniqueName.isEmpty()) {
			shoutSupplier = hamonTechniqueShouts.get(techniqueName);
		}
		if (shoutSupplier == null) {
			shoutSupplier = hamonShout;
		}
		return shoutSupplier != null ? shoutSupplier.get() : null;
	}

	protected int getHamonCooldown(Power<?> context, int ticksHeld) {
		// 1.16 Action.getCooldownAdditional was 0 for a Creative user, getCooldownTechnical was not
		if (isCreative(context)) {
			return getCooldownTechnical(context);
		}
		return hamonCooldownTicks;
	}

	protected float getHeldTickEnergyCost(Power<?> context, int ticksHeld) {
		if (isCreative(context)) {
			return 0.0F;
		}
		return heldTickEnergyCost;
	}

	// 1.16 NonStandAction.getHeldTickEnergyCost: the configured cost in every game mode, which is what a held
	// technique's stat points are counted from. Only the drain is skipped for a Creative user.
	protected float getConfiguredHeldTickEnergyCost() {
		return heldTickEnergyCost;
	}

	protected boolean isHamonHoldToFire() {
		return hamonHoldToFireTicks > 0;
	}

	protected int getHamonHoldToFireTicks() {
		return hamonHoldToFireTicks;
	}

	@Override
	protected float getWindupHoldToFireIndicatorLength() {
		return hamonHoldToFireTicks;
	}

	// A hold-to-fire technique charges in its windup, as 1.16 held it before it fired.
	@Override
	public boolean isActionHeld(EntityActionInstance action) {
		return isHamonHoldToFire() && action.getPhase() == ActionPhase.WINDUP || super.isActionHeld(action);
	}

	protected boolean consumeHeldRuntimeTick(LivingEntity user, int ticksHeld) {
		Power<?> context = getUserPower(user);
		HamonData hamon = getHamonData(context);
		if (hamon == null || hamon.isMeditating()) {
			return false;
		}
		float tickCost = getHeldTickEnergyCost(context, ticksHeld);
		return tickCost <= 0.0F || isCreative(context) || hamon.consumeEnergy(tickCost, user);
	}

	protected void onHeldTick(HamonHeldActionInstance action, LivingEntity user, Power<?> context, HamonData hamon, int ticksHeld) {
	}

	// 1.16 held a technique from the press until it fired or was released: a hold-to-fire one holds while it
	// charges (and after firing only if it keeps holding), any other held one while it performs.
	protected boolean isHeldTickPhase(@Nullable ActionPhase phase) {
		if (phase == ActionPhase.WINDUP) {
			return isHamonHoldToFire();
		}
		return phase == ActionPhase.PERFORM && (!isHamonHoldToFire() || hamonContinueHoldingAfterFire);
	}

	/**
	 * 1.16 PowerBaseImpl.tickHeldAction re-checked the held action's requirements on every server held tick,
	 * before its hold tick; a failed check ended the hold with its message. By default nothing is re-checked.
	 */
	protected ConditionCheck checkHeldTickConditions(HamonHeldActionInstance action, LivingEntity user, Power<?> context) {
		return ConditionCheck.POSITIVE;
	}

	// 1.16 HamonAction, NonStandAction and Action.checkConditions as they ran again on every held tick and before a
	// released hold fired: the bloodstream, a dying body, meditation, some energy or breath left, then the held items.
	@Override
	protected ConditionCheck checkHeldSpecificConditions(EntityActionInstance action, Power<?> context) {
		HamonData hamon = getHamonData(context);
		LivingEntity user = context.getUser();
		if (hamon == null || user == null) {
			return ConditionCheck.NEGATIVE;
		}
		if (hamon.getBloodstreamEfficiency(user) <= 0.0F) {
			return ConditionCheck.createNegative("hamon_no_bloodstream");
		}
		if (JojoDefinitions.isDyingBody(user)) {
			return ConditionCheck.createNegative("dying_hamon");
		}
		if (hamon.isMeditating()) {
			return ConditionCheck.NEGATIVE;
		}
		if (!hasHeldEnergy(context, hamon)) {
			return ConditionCheck.createNegative("no_energy_hamon");
		}
		return checkHeldItems(user);
	}

	// NonStandAction.checkEnergy during a hold asked for the cost plus at least one held tick; Hamon energy passes
	// while any energy or breath is left.
	protected boolean hasHeldEnergy(Power<?> context, HamonData hamon) {
		float needed = energyCost + getHeldTickEnergyCost(context, 0);
		LivingEntity user = context != null ? context.getUser() : null;
		return needed <= 0.0F || isCreative(context) || hamon.hasEnergy(needed, user);
	}

	/**
	 * 1.16 Action.checkHeldItems: the free hands or the soap a technique needs, on the press and on every held tick.
	 */
	protected ConditionCheck checkHeldItems(LivingEntity user) {
		return ConditionCheck.POSITIVE;
	}

	// 1.16 stopHeldAction(false) never fired a hold-to-fire technique: a stopped charge is dropped.
	@Override
	public void stopHeldActionOnGettingAttacked(EntityActionInstance action) {
		if (isHamonHoldToFire() && action.getPhase() == ActionPhase.WINDUP) {
			action.forceStop();
			action.syncPhaseChanges();
			return;
		}
		super.stopHeldActionOnGettingAttacked(action);
	}

	protected void syncHeldRuntimeTick(LivingEntity user, HamonData hamon, int ticksHeld) {
		if (ticksHeld % 5 == 0) {
			hamon.syncOnUpdate(user);
		}
	}

	protected float getHamonEnergyNeeded(Power<?> context, int ticksHeld) {
		float cost = energyCost;
		if (isHamonHoldToFire() || isHoldAction()) {
			cost += getHeldTickEnergyCost(context, ticksHeld) * Math.max(getHamonHoldToFireTicks() - ticksHeld, 1);
		}
		return cost;
	}

	protected boolean hasHamonEnergy(Power<?> context, HamonData hamon) {
		float needed = getHamonEnergyNeeded(context, 0);
		LivingEntity user = context != null ? context.getUser() : null;
		return needed <= 0.0F || isCreative(context) || hamon.hasEnergy(needed, user);
	}

	@Nullable
	protected HamonData getHamonData(Power<?> context) {
		if (context == null) {
			return null;
		}
		PowerData data = context.getDataForAbility(this);
		return data instanceof HamonData hamon ? hamon : null;
	}

	protected boolean isCreative(Power<?> context) {
		return context != null && context.getUser() instanceof Player player && player.getAbilities().instabuild;
	}

	// 1.16 HamonAction.changesAuraColor: whether using the technique replaces the one the aura remembers.
	protected boolean changesAuraColor() {
		return true;
	}

	/** The part of the user's body the technique goes through, where an undead user's own Hamon breaks out of it. */
	protected Limb usedLimb() {
		return Limb.MAIN_ARM;
	}

	/**
	 * A single technique came out: what it costs an undead user's own body ({@link UndeadHamonBurn}), by the energy asked for
	 * at its registration. One registered without a price that is paid elsewhere calls UndeadHamonBurn where it strikes.
	 */
	protected void burnUndeadUser(LivingEntity user) {
		float price = energyCost + heldTickEnergyCost * hamonHoldToFireTicks;
		if (price > 0.0F) {
			UndeadHamonBurn.move(user, Weight.ofEnergy(price), usedLimb());
		}
	}

	/**
	 * One held tick of a technique that goes on while it is held was paid: every {@link SunburstState#BEAT_TICKS} of them
	 * burn an undead user's own body, the first at once. An attack costs a light move's loss a second, anything cheaper half.
	 */
	private void burnUndeadUserWhileHeld(LivingEntity user, int ticksHeld) {
		if (heldTickEnergyCost > 0.0F && ticksHeld % SunburstState.BEAT_TICKS == 0) {
			boolean isAttack = heldTickEnergyCost * 20.0F >= Weight.LIGHT_MAX_ENERGY;
			float beatsPerSecond = 20.0F / SunburstState.BEAT_TICKS;
			UndeadHamonBurn.beat(user, Weight.LIGHT, (isAttack ? 1.0F : 0.5F) / beatsPerSecond, usedLimb());
		}
	}

	public static class HamonRuntimeActionInstance extends EntityActionInstance {
		private boolean runtimeApplied;
		private boolean pressShoutPlayed;

		public HamonRuntimeActionInstance(EntityActionType ability) {
			super(ability);
		}

		@Override
		protected ActionTarget captureActionTargetFromAim(LivingEntity aimingEntity) {
			return setActionTargetSnapshot(HamonAbilityHelpers.getAimTarget(aimingEntity, aimingEntity.level()));
		}

		// 1.16 HamonAction.afterClick: an accepted technique becomes the one the aura takes its colour from.
		// Here rather than in onActionSet, which the techniques override.
		@Override
		public void _onActionStarted(@Nullable EntityActionInstance prevAction) {
			HamonActionRuntimeAbility technique = hamonAbility();
			LivingEntity user = getPowerUser();
			if (technique != null && user != null && technique.changesAuraColor()) {
				HamonData hamon = technique.getHamonData(technique.getUserPower(user));
				if (hamon != null) {
					hamon.setLastAuraAbility(technique.name());
				}
			}
			super._onActionStarted(prevAction);
		}

		@Override
		protected void _onTick() {
			HamonActionRuntimeAbility pressed = hamonAbility();
			// 1.16 PowerBaseImpl.onClickAction said a hold-to-fire technique's line on the press, not when it fired
			if (!pressShoutPlayed && pressed != null && pressed.isHamonHoldToFire()
					&& getPhase() == ActionPhase.WINDUP && !level().isClientSide()) {
				pressShoutPlayed = true;
				LivingEntity user = getPowerUser();
				HamonData hamon = user != null ? pressed.getHamonData(pressed.getUserPower(user)) : null;
				if (hamon != null) {
					pressed.sayHamonShout(user, hamon);
				}
			}
			LivingEntity undeadToBurn = null;
			if (!runtimeApplied && getPhase() == ActionPhase.PERFORM && getPhaseTick() < 1) {
				runtimeApplied = true;
				LivingEntity user = getPowerUser();
				if (!level().isClientSide() && user != null && hamonAbility() != null) {
					if (!hamonAbility().consumeRuntimeOnPerform(user)) {
						forceStop();
						syncPhaseChanges();
						return;
					}
					undeadToBurn = burnsByBeats() ? null : user;
				}
			}
			super._onTick();
			if (undeadToBurn != null && hamonAbility() != null) {
				// after its work, which a user burst by it has still done
				hamonAbility().burnUndeadUser(undeadToBurn);
			}
		}

		/** Whether an undead user is burnt while the technique is held, not once as it comes out. */
		boolean burnsByBeats() {
			return false;
		}

		@Nullable
		protected HamonActionRuntimeAbility hamonAbility() {
			return ability instanceof HamonActionRuntimeAbility hamonAbility ? hamonAbility : null;
		}

		@Override
		public void onSetPhase(ActionPhase newPhase) {
			HamonActionRuntimeAbility hamonAbility = hamonAbility();
			if (hamonAbility != null && hamonAbility.isHamonHoldToFire()
					&& (newPhase == ActionPhase.WINDUP
							|| newPhase == ActionPhase.PERFORM && hamonAbility.hamonContinueHoldingAfterFire)) {
				userWalkSpeed = hamonAbility.heldWalkSpeed;
			}
			else {
				userWalkSpeed = 1.0F;
			}
		}

		protected boolean resolveHamonHoldToFireRelease() {
			HamonActionRuntimeAbility hamonAbility = hamonAbility();
			if (hamonAbility != null && hamonAbility.isHamonHoldToFire() && getPhase() == ActionPhase.WINDUP) {
				// 1.16 stopHeldAction(true) checked the requirements once more before the released charge fired.
				if (getPhaseTick() >= hamonAbility.getHamonHoldToFireTicks() && hamonAbility.canFireReleasedHold(this)) {
					setPhaseStart(ActionPhase.PERFORM);
				}
				else {
					forceStop();
				}
				syncPhaseChanges();
				return true;
			}
			return false;
		}

		@Override
		public void onButtonStopHold() {
			resolveHamonHoldToFireRelease();
		}

		@Override
		public void onActionCleared(EntityActionInstance newAction) {
			userWalkSpeed = 1.0F;
		}
	}

	public static class HamonHeldActionInstance extends HamonRuntimeActionInstance {
		protected int ticksHeld;

		public HamonHeldActionInstance(EntityActionType ability) {
			super(ability);
		}

		boolean payHeldTick(HamonActionRuntimeAbility technique, LivingEntity user, HamonData hamon) {
			return level().isClientSide() || technique.consumeHeldRuntimeTick(user, ticksHeld);
		}

		@Override
		public void onSetPhase(ActionPhase newPhase) {
			HamonActionRuntimeAbility hamonAbility = hamonAbility();
			userWalkSpeed = hamonAbility != null && hamonAbility.isHeldTickPhase(newPhase) ? hamonAbility.heldWalkSpeed : 1.0F;
		}

		// 1.16 onHoldTick ran on every held tick, a hold-to-fire technique's charge included; once it fired, it was no longer held.
		@Override
		public void actionTick() {
			HamonActionRuntimeAbility hamonAbility = hamonAbility();
			if (hamonAbility == null || !hamonAbility.isHeldTickPhase(getPhase())) {
				return;
			}
			LivingEntity user = getPowerUser();
			Power<?> context = user != null ? hamonAbility.getUserPower(user) : null;
			HamonData hamon = hamonAbility.getHamonData(context);
			if (!level().isClientSide()) {
				if (user == null || hamon == null) {
					forceStop();
					syncPhaseChanges();
					return;
				}
				ConditionCheck check = hamonAbility.checkHeldTickConditions(this, user, context);
				if (!check.isPositive()) {
					ConditionCheck.sendActionFailedMessage(hamonAbility, check, user);
					forceStop();
					syncPhaseChanges();
					return;
				}
			}
			if (user != null && hamon != null) {
				if (!payHeldTick(hamonAbility, user, hamon)) {
					forceStop();
					syncPhaseChanges();
					return;
				}
				hamonAbility.onHeldTick(this, user, context, hamon, ticksHeld);
				if (!level().isClientSide()) {
					hamonAbility.syncHeldRuntimeTick(user, hamon, ticksHeld);
					if (burnsByBeats()) {
						hamonAbility.burnUndeadUserWhileHeld(user, ticksHeld);
					}
				}
			}
			ticksHeld++;
		}

		@Override
		boolean burnsByBeats() {
			HamonActionRuntimeAbility hamonAbility = hamonAbility();
			return hamonAbility != null && !hamonAbility.isHamonHoldToFire();
		}

		@Override
		public void onButtonStopHold() {
			if (resolveHamonHoldToFireRelease()) {
				return;
			}
			forceStop();
			syncPhaseChanges();
		}

		@Override
		public void onActionCleared(EntityActionInstance newAction) {
			userWalkSpeed = 1.0F;
		}
	}
}
