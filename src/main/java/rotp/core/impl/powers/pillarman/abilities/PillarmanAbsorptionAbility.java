package rotp.core.impl.powers.pillarman.abilities;

import rotp.core.client.sound.ClientsideSoundsHelper;
import rotp.core.JojoModConfig;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.stand.StandUserSize;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.PowerClass;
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
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTarget.TargetType;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.util.functions.DamageUtil;
import rotp.core.util.functions.UtilFunctions;
import rotp.core.impl.powers.hamon.abilities.HamonProtectionAbility;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.impl.powers.pillarman.PillarmanPowerType;

import net.minecraft.core.Holder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

public class PillarmanAbsorptionAbility extends PillarmanActionAbility {
	private static final double MAX_RANGE_SQ_ENTITY_TARGET = 4.0D;

	public PillarmanAbsorptionAbility(AbilityType<?> abilityType, AbilityId abilityId) {
		super(abilityType, abilityId, 2, PillarmanMode.NONE, true, 0.0F, AbsorptionInstance::new);
		setButtonHoldPhase(ActionPhase.PERFORM);
		setDefaultPhaseLength(ActionPhase.WINDUP, 0);
		setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
		setIgnoresPerformerStun();
	}

	@Override
	public ConditionCheck checkSpecificConditions(rotp.core.powersystem.Power<?> context) {
		ConditionCheck check = super.checkSpecificConditions(context);
		if (!check.isPositive()) {
			return check;
		}
		LivingEntity user = context.getUser();
		if (user == null) {
			return ConditionCheck.NEGATIVE;
		}
		if (!UtilFunctions.isHandFree(
				user, InteractionHand.MAIN_HAND)) {
			return ConditionCheck.createNegative("hand");
		}
		Level level = user.level();
		if (level.getDifficulty() == Difficulty.PEACEFUL) {
			return ConditionCheck.createNegative("peaceful");
		}
		if (findAbsorptionTarget(user, level) == null) {
			// 1.16 Action.checkRangeAndTarget; a running hold only pauses (actionTick)
			return ActionTargetRange.isEntityTargetOutOfRange(user, LivingComponentAction.getAimTarget(user),
					absorptionRangeSq(user)) ? ConditionCheck.createNegative("target_too_far") : ConditionCheck.NEGATIVE;
		}
		return ConditionCheck.POSITIVE;
	}

	/*
	 * 1.16 PowerBaseImpl.checkRequirements on every held tick checked the target first: with no living one in reach the
	 * hold-only Absorption went on without absorbing (continueHold) and nothing else was asked; with one, a filled hand
	 * or Peaceful ended the hold with its message.
	 */
	@Override
	protected ConditionCheck checkHeldSpecificConditions(EntityActionInstance action, rotp.core.powersystem.Power<?> context) {
		LivingEntity user = context.getUser();
		if (user == null) {
			return ConditionCheck.NEGATIVE;
		}
		if (findAbsorptionTarget(user, user.level()) == null) {
			return ConditionCheck.NEGATIVE_CONTINUE_HOLD;
		}
		return checkSpecificConditions(context);
	}

	@Override
	public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf extraClientInput,
			InputMethod inputMethod, float clickHoldResolveTime, BufferingState bufferingState) {
		if (!level.isClientSide() && user != null) {
			LivingEntity target = findAbsorptionTarget(user, level);
			if (target != null && !wouldBufferInput(user) && refusesAbsorption(user, target)) {
				return null;
			}
		}
		return super.onKeyPress(level, user, extraClientInput, inputMethod, clickHoldResolveTime, bufferingState);
	}

	private static boolean refusesAbsorption(LivingEntity user, LivingEntity target) {
		return PowerEffectImmunity.isImmune(target, user, PowerClass.PLAYER_POWER,
				PillarmanPowerType.PILLAR_MAN_ABSORPTION.getId(), Kind.VITALS);
	}

	public static boolean absorb(LivingEntity attacker, LivingEntity target, float absorbDamage) {
		Level level = attacker.level();
		if (level.isClientSide() || refusesAbsorption(attacker, target)) {
			return false;
		}
		float damage = absorbDamage * StandUserSize.power(attacker).statScale();
		// 1.16 names the absorber only for the Hamon check and deals the damage itself without an attacker
		if (HamonProtectionAbility.preventBlockDamage(target,
				DamageUtil.make(level, ModDamageTypes.PILLAR_MAN_ABSORPTION, attacker, attacker), damage)) {
			return false;
		}
		return dealAbsorptionDamage(target, damage, DamageUtil.make(level, ModDamageTypes.PILLAR_MAN_ABSORPTION), absorbDamage);
	}

	public static boolean dealAbsorptionDamage(LivingEntity target, float absorbDamage, DamageSource damageSource) {
		return dealAbsorptionDamage(target, absorbDamage, damageSource, absorbDamage);
	}

	private static boolean dealAbsorptionDamage(LivingEntity target, float damage, DamageSource damageSource, float baseDamage) {
		boolean hurt = target.hurt(damageSource, damage);
		if (hurt) {
			int duration = Mth.floor(20.0F * baseDamage);
			addOrExtendEffect(target, MobEffects.MOVEMENT_SLOWDOWN, duration, 1);
			addOrExtendEffect(target, MobEffects.DIG_SLOWDOWN, duration, 1);
			addOrExtendEffect(target, MobEffects.WEAKNESS, duration, 1);
			addOrExtendEffect(target, MobEffects.CONFUSION, duration, 1);
		}
		return hurt;
	}

	private static void addOrExtendEffect(LivingEntity target, Holder<MobEffect> effect, int duration, int amplifier) {
		MobEffectInstance old = target.getEffect(effect);
		int newDuration = duration + (old != null ? old.getDuration() : 0);
		target.addEffect(new MobEffectInstance(effect, newDuration, amplifier));
	}

	private static float bloodDrainMultiplier(Level level) {
		var values = JojoModConfig.getCommonConfigInstance(false).bloodDrainMultiplier.get();
		if (values.isEmpty()) {
			return 1.0F;
		}
		int index = Mth.clamp(level.getDifficulty().getId(), 0, values.size() - 1);
		return values.get(index).floatValue();
	}

	private static double absorptionRangeSq(LivingEntity user) {
		return ActionTargetRange.scaledRangeSq(user, MAX_RANGE_SQ_ENTITY_TARGET);
	}

	private static LivingEntity findAbsorptionTarget(LivingEntity user, Level level) {
		ActionTarget target = LivingComponentAction.getAimTarget(user);
		if (target.getType() == TargetType.ENTITY && target.getMainEntity() instanceof LivingEntity livingTarget
				&& livingTarget != user && livingTarget.isAlive()
				&& ActionTargetRange.isEntityWithinRange(user, livingTarget, absorptionRangeSq(user))) {
			return livingTarget;
		}
		return null;
	}

	public static class AbsorptionInstance extends EntityActionInstance {
		public AbsorptionInstance(EntityActionType ability) {
			super(ability);
		}

		@Override
		public void onSetPhase(ActionPhase newPhase) {
			super.onSetPhase(newPhase);
			if (newPhase == ActionPhase.PERFORM && level().isClientSide()) {
				LivingEntity user = getPowerUser();
				if (user != null) {
					ClientsideSoundsHelper.playLoopingActionSound(ModSoundEvents.PILLAR_MAN_ABSORPTION.get(), user, this,
							ActionPhase.PERFORM, 1.25F, 0.8F);
				}
			}
		}

		@Override
		public void actionTick() {
			Level level = level();
			if (level.isClientSide() || getPhase() != ActionPhase.PERFORM) {
				return;
			}
			LivingEntity user = getPowerUser();
			if (user == null) {
				return;
			}
			LivingEntity target = findAbsorptionTarget(user, level);
			if (target != null && absorb(user, target, 2.0F)) {
				PlayerPower.getPowerData(user, PillarmanPowerType.PILLAR_MAN).ifPresent(data -> {
					data.addEnergy(user, bloodDrainMultiplier(level) * 35.0F);
					data.syncOnUpdate(user);
				});
			}
		}

		@Override
		public void onButtonStopHold() {
			forceStop();
			syncPhaseChanges();
		}

		@Override
		public boolean canBeCancelledInto(EntityActionType cancellingAbility) {
			return true;
		}

		// 1.16 PillarmanAbsorption.heldAllowsOtherAction
		@Override
		public boolean heldAllowsOtherAbilities() {
			return true;
		}
	}
}
