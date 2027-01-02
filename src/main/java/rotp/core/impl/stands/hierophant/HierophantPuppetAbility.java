package rotp.core.impl.stands.hierophant;

import java.util.List;

import javax.annotation.Nullable;

import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.impl.stands.hierophant.HierophantPuppetAdmission.Refusal;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetAim;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.subsystems.target.AimingEntity;
import rotp.core.subsystems.target.StandPrecisionRay;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

public class HierophantPuppetAbility extends StandEntityAbility {
	/** Paid once, as it goes in. */
	private static final float STAMINA_COST = 75.0F;
	/** How long it takes to unravel into threads and find the mouth. */
	private static final float UNRAVEL_TICKS = 15.0F;
	/** Somebody further away than it reaches is still seen, so that the answer is "too far" and not "nobody". */
	private static final double LOOK_FOR_SOMEBODY_BLOCKS = 32.0D;

	public HierophantPuppetAbility(AbilityType<?> abilityType, AbilityId abilityId) {
		super(abilityType, abilityId, PuppetingAction::new);
		setDefaultPhaseLength(ActionPhase.WINDUP, UNRAVEL_TICKS);
	}

	@Override
	public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf extraClientInput,
			InputMethod inputMethod, float clickHoldResolveTime, BufferingState bufferingState) {
		if (!level.isClientSide()) {
			StandPower power = PowerClass.STAND.get(user);
			if (power != null) {
				List<HierophantPuppetEffect> effects = power.userStandEffects
						.getEffectsOfType(ModStandAbilities.EFFECT_HG_PUPPET.get())
						.toList();
				if (!effects.isEmpty()) {
					boolean tearing = StandManualInput.isShiftHeld(user);
					effects.forEach(puppet -> puppet.comeOut(tearing));
					return null;
				}
			}
		}

		return super.onKeyPress(level, user, extraClientInput, inputMethod, clickHoldResolveTime, bufferingState);
	}

	/*
	 * While its user has a puppet, a press lets it go at once (onKeyPress) and never waits in the input buffer behind the
	 * Stand's task, so the slot is drawn by its requirements, as 1.16 drew a press its Stand's task did not queue.
	 */
	@Override
	public boolean isQueuedBehindStandTask(LivingEntity user) {
		return !hasPuppetUnderControl(StandPower.get(user)) && super.isQueuedBehindStandTask(user);
	}

	@Override
	public ConditionCheck checkSpecificConditions(Power<?> context) {
		ConditionCheck check = super.checkSpecificConditions(context);
		LivingEntity user = context.getUser();
		if (!check.isPositive() || user == null || hasPuppetUnderControl(PowerClass.STAND.cast(context))) {
			return check;
		}
		// it takes somebody's hands on the keys to move a body
		if (!(user instanceof Player)) {
			return ConditionCheck.NEGATIVE;
		}
		check = StandAbilityStamina.check(this, context, STAMINA_COST, false);
		if (!check.isPositive()) {
			return check;
		}
		LivingEntity body = aimedBody(user);
		Refusal refusal = body != null ? HierophantPuppetAdmission.refusal(user, body) : null;
		return refusal != null ? refusal.check() : ConditionCheck.POSITIVE;
	}

	@Nullable
	@Override
	public HeldInput setOrBufferAction(Level level, LivingEntity user, LivingEntity performer, InputMethod inputMethod,
			FriendlyByteBuf extraClientInput, float skipWindupTime, BufferingState bufferingState) {
		if (user != null && !wouldBufferInput(user)) {
			Refusal refusal = HierophantPuppetAdmission.refusal(user, aimedBody(user));
			if (refusal != null) {
				ConditionCheck.sendActionFailedMessage(this, refusal.check(), user);
				return null;
			}
		}
		return super.setOrBufferAction(level, user, performer, inputMethod, extraClientInput, skipWindupTime, bufferingState);
	}

	@Override
	public void initActionFromConfig(EntityActionInstance action, Level level, LivingEntity powerUser, LivingEntity performer) {
		super.initActionFromConfig(action, level, powerUser, performer);
		if (!level.isClientSide() && action instanceof PuppetingAction puppeting) {
			LivingEntity body = aimedBody(powerUser);
			if (body != null) {
				puppeting.targetEntity = body;
				puppeting.standRotationTarget = new ActionTarget(body);
				puppeting.aimAs = AimingEntity.STAND;
			}
		}
	}

	// who can be entered is the admission's answer alone, one's own creatures included
	@Override
	protected boolean keepsTaskTargetEntity(StandEntity standEntity, Entity entity) {
		return entity instanceof LivingEntity && entity != standEntity && entity != standEntity.getUser();
	}

	@Override
	public boolean canTargetEntityForAiming(StandEntity standEntity, Entity target) {
		return target.isAlive() && canPickEntityForAiming(target) && keepsTaskTargetEntity(standEntity, target);
	}

	@Override
	public boolean canContinueAction(EntityActionInstance action) {
		if (action instanceof PuppetingAction puppeting && puppeting.getPhase() == ActionPhase.WINDUP
				&& !puppeting.level().isClientSide()) {
			LivingEntity user = puppeting.getPowerUser();
			Refusal refusal = HierophantPuppetAdmission.refusal(user, puppeting.targetEntity);
			if (refusal != null) {
				ConditionCheck.sendActionFailedMessage(this, refusal.check(), user);
				return false;
			}
		}
		return super.canContinueAction(action);
	}

	@Override
	public float getStaminaCost(Power<?> context) {
		return hasPuppetUnderControl(PowerClass.STAND.cast(context)) ? 0.0F : STAMINA_COST;
	}

	/** Whom the user's crosshair is on, or its Stand's while that is steered by hand; null for nobody. Both sides. */
	@Nullable
	private static LivingEntity aimedBody(LivingEntity user) {
		StandEntity stand = StandUtil.getSummonedStand(user);
		LivingEntity aiming = stand != null && stand.isManuallyControlled() ? stand : user;
		ActionTargetAim sent = !user.level().isClientSide() ? LivingComponentAction.getAim(user) : null;
		if (sent != null && sent.isClientEntityMissing()) {
			return null;
		}
		LivingEntity body = livingOf(LivingComponentAction.getAimTarget(user));
		if (body == null && stand != null) {
			body = livingOf(look(user, aiming, stand,
					Math.sqrt(ActionTargetRange.scaledRangeSq(user, ActionTargetRange.DEFAULT_ENTITY_RANGE_SQ))));
			if (body == null) {
				body = livingOf(StandPrecisionRay.crosshair(aiming, stand, LOOK_FOR_SOMEBODY_BLOCKS, true, true));
			}
		}
		return body;
	}

	private static ActionTarget look(LivingEntity user, LivingEntity aiming, StandEntity stand, double reach) {
		return StandEntityPunchAbility.aimAssist(user)
				? StandPrecisionRay.trace(aiming, stand, reach, 0.0D, true, true)
				: StandPrecisionRay.crosshair(aiming, stand, reach, true, true);
	}

	@Nullable
	private static LivingEntity livingOf(ActionTarget target) {
		return target.getMainEntity() instanceof LivingEntity living ? living : null;
	}

	public static class PuppetingAction extends EntityActionInstance {
		@Nullable public LivingEntity targetEntity;

		public PuppetingAction(EntityActionType ability) {
			super(ability);
		}

		@Override
		public void onActionSet(@Nullable EntityActionInstance prevAction) {
			if (targetEntity == null && standRotationTarget != null
					&& standRotationTarget.getEntity() instanceof LivingEntity targetLiving) {
				this.targetEntity = targetLiving;
			}
			if (getPerformer() instanceof StandEntity hierophant) {
				StandUtil.playStandEntitySound(hierophant, ModSoundEvents.HIEROPHANT_GREEN_TENTACLES, 1.0F, 1.0F);
			}
		}

		@Override
		public void actionPerformEnd() {
			if (!level().isClientSide() && ability instanceof HierophantPuppetAbility puppet) {
				puppet.goInside(this);
			}
		}
	}

	private void goInside(PuppetingAction action) {
		LivingEntity user = action.getPowerUser();
		StandPower power = StandPower.get(user);
		if (power == null || isInsideAPuppet(power)) {
			return;
		}
		Refusal refusal = HierophantPuppetAdmission.refusal(user, action.targetEntity);
		ConditionCheck check = refusal != null ? refusal.check() : StandAbilityStamina.check(this, power, STAMINA_COST, false);
		if (check.isPositive()) {
			HierophantPuppetEffect puppet = ModStandAbilities.EFFECT_HG_PUPPET.get().create(user.level());
			power.userStandEffects.addEffect(puppet.withTarget(action.targetEntity));
			if (!puppet.isStopped()) {
				StandAbilityStamina.consume((Ability) this, power, STAMINA_COST, false);
				return;
			}
			power.userStandEffects.removeEffect(puppet);
			check = Refusal.IMMUNE.check();
		}
		ConditionCheck.sendActionFailedMessage(this, check, user);
	}

	public static boolean hasPuppetUnderControl(StandPower userPower) {
		return userPower != null && userPower.userStandEffects
				.getEffectOfType(ModStandAbilities.EFFECT_HG_PUPPET.get())
				.isPresent();
	}

	private static final ConditionCheck INSIDE_A_PUPPET = ConditionCheck.createNegative("hierophant_puppet");

	/*
	 * Inside its puppet Hierophant Green cannot fight outside, as in the manga, where it works a body from inside it (owner,
	 * 2026-11-13; 1.16 had no puppet, the official 1.21.1 port left every ability usable). Registered as a refusal so that
	 * every place the core checks conditions asks it: the HUD, the press on both sides, a queued press, a held tick. Only
	 * the puppet's own controls stay: this ability, which lets the puppet go, and the manual control key, which switches
	 * the puppet's control (HierophantPuppetEffect.onManualControlToggle) and which refusals never ask.
	 */
	@Nullable
	static ConditionCheck refuseInsideAPuppet(Ability ability, Power<?> context, LivingEntity user) {
		if (ability.abilityId.powerClass() != PowerClass.STAND || ability instanceof HierophantPuppetAbility) {
			return null;
		}
		return isInsideAPuppet(PowerClass.STAND.cast(context)) ? INSIDE_A_PUPPET : null;
	}

	// a puppet that was let go stays listed until its user's next effect tick
	private static boolean isInsideAPuppet(@Nullable StandPower userPower) {
		return userPower != null && userPower.userStandEffects
				.getEffectsOfType(ModStandAbilities.EFFECT_HG_PUPPET.get())
				.anyMatch(puppet -> !puppet.isStopped());
	}

	/** Whether this user steers the body Hierophant Green is in, so that the attack and use keys are that body's. Both sides. */
	public static boolean isSteeringItsPuppet(LivingEntity user) {
		StandPower power = StandPower.get(user);
		Entity steered = EntityComponentController.getControlTarget(user);
		return power != null && steered != null && power.userStandEffects
				.getEffectsOfType(ModStandAbilities.EFFECT_HG_PUPPET.get())
				.anyMatch(puppet -> !puppet.isStopped() && puppet.getTargetLiving() == steered);
	}

	protected String releaseSpriteName;
	@Override
	protected void initVariationAssets() {
		this.releaseSpriteName = this.spriteName + "_release";
	}

	@Override
	public String getSpriteName(Power<?> context) {
		if (hasPuppetUnderControl(PowerClass.STAND.cast(context))) {
			return releaseSpriteName;
		}
		return super.getSpriteName(context);
	}

	@Override
	public Component getName(Power<?> context) {
		if (hasPuppetUnderControl(PowerClass.STAND.cast(context))) {
			return abilityName(context, StandManualInput.isShiftHeld(context.getUser()) ? ".tear" : ".release");
		}
		return super.getName(context);
	}
}
