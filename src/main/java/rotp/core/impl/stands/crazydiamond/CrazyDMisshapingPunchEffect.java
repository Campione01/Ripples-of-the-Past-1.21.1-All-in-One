package rotp.core.impl.stands.crazydiamond;

import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.powersystem.PowerClass;
import rotp.core.client.ClientGlobals;
import rotp.core.client.sound.ClientsideSoundsHelper;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectType;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.subsystems.nullification.StandStatusOrigins;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility.StandEntityHeavyPunch;
import rotp.core.powersystem.standpower.StandSpecials;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

public class CrazyDMisshapingPunchEffect extends StandEffectInstance {
	private static final int EFFECT_DURATION = 60;

	public CrazyDMisshapingPunchEffect(EntityCustomEffectType<?> effectType) {
		super(effectType);
		isFromStandAction = true;
	}

	@Override
	protected void start() {}

	@Override
	protected void tick() {
		if (!level.isClientSide()) {
			if (standAction == null) {
				remove();
				return;
			}
			else if (standAction.getActionTicksLeft() <= 1 && standAction.punchedTarget != null && standAction.punchedTarget.getEntity() instanceof LivingEntity target) {
				CrazyDTargetHitPart hitPart = standAction instanceof StandEntityHeavyPunch punch ? CrazyDMisshapingPunchInput.recordedPart(punch) : null;
				// 1.16 standTickRecovery did nothing without the part the finisher recorded
				if (hitPart != null) {
					LivingEntity affected = StandUtil.getStandUser(target);
					applyMisshaping(affected, hitPart);
					affected.heal(standAction.lastDamageDealtToLiving * 0.5F);
				}
				remove();
			}
			else if (standAction.isOver()) {
				remove();
			}
		}
		else {
			tickClientRestorationVisuals();
		}
	}

	@Override
	protected void stop() {}

	private void applyMisshaping(LivingEntity target, CrazyDTargetHitPart hitPart) {
		if (!PowerEffectImmunity.isProtected(target)) {
			applyMisshapingState(target, hitPart);
			return;
		}
		if (!PowerEffectImmunity.isImmune(target, getStandUser(), PowerClass.STAND, effectType.registryKey, Kind.STATE)) {
			PowerEffectImmunity.runAfterPass(target, Kind.STATE, () -> applyMisshapingState(target, hitPart));
		}
	}

	private void applyMisshapingState(LivingEntity target, CrazyDTargetHitPart hitPart) {
		int misshapen = StandSpecials.CD_MISSHAPEN_SECONDS.ticks(userPower);
		LivingEntity user = getStandUser();
		switch (hitPart) {
		case HEAD -> {
			StandStatusOrigins.apply(target, new MobEffectInstance(MobEffects.CONFUSION, EFFECT_DURATION, 0, false, false, true), user);
			StandStatusOrigins.apply(target, new MobEffectInstance(ModStatusEffects.MISSHAPEN_FACE, misshapen, 0, false, false, true), user);
		}
		case TORSO_ARMS -> {
			StandStatusOrigins.apply(target, new MobEffectInstance(MobEffects.WEAKNESS, EFFECT_DURATION, 0, false, false, true), user);
			StandStatusOrigins.apply(target, new MobEffectInstance(MobEffects.DIG_SLOWDOWN, EFFECT_DURATION, 1, false, false, true), user);
			StandStatusOrigins.apply(target, new MobEffectInstance(ModStatusEffects.MISSHAPEN_ARMS, misshapen, 0, false, false, true), user);
		}
		case LEGS -> {
			StandStatusOrigins.apply(target, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, EFFECT_DURATION, 1, false, false, true), user);
			StandStatusOrigins.apply(target, new MobEffectInstance(ModStatusEffects.MISSHAPEN_LEGS, misshapen, 0, false, false, true), user);
		}
		}
	}

	private void tickClientRestorationVisuals() {
		if (standAction == null || standAction.isOver() || standAction.punchedTarget == null) {
			return;
		}
		Entity entity = standAction.punchedTarget.getEntity();
		if (entity instanceof LivingEntity target && target.isAlive()) {
			CrazyDHealAbility.addParticlesAround(StandUtil.getStandUser(target));
			if (tickCount == 1) {
				if (standAction.getPerformer() instanceof StandEntity stand) {
					if (ClientGlobals.canHearStand(stand)) {
						level.playLocalSound(target.getX(), target.getY(0.5), target.getZ(),
								ClientsideSoundsHelper.withStandSkin(ModSoundEvents.CRAZY_DIAMOND_FIX_STARTED.get(), stand),
								stand.getSoundSource(), 1.0F, 1.0F, false);
					}
				}
				else {
					level.playLocalSound(target.getX(), target.getY(0.5), target.getZ(),
							ModSoundEvents.CRAZY_DIAMOND_FIX_STARTED.get(), target.getSoundSource(), 1.0F, 1.0F, false);
				}
			}
		}
	}

}
