package rotp.core.impl.powers.pillarman.abilities;

import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.stand.StandUserSize;
import rotp.core.client.particle.CustomParticlesHelper;
import rotp.core.init.ModParticles;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.impl.powers.pillarman.PillarmanPowerType;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class PillarmanLightFlashAbility extends PillarmanActionAbility {
	protected static final int HOLD_TO_FIRE_TICKS = 40;
	private static final int RANGE = 16;

	public PillarmanLightFlashAbility(AbilityType<?> abilityType, AbilityId abilityId) {
		super(abilityType, abilityId, -1, PillarmanMode.LIGHT, false, 25.0F, 0.0F, 0.0F, 80,
				LightFlashInstance::new);
		setButtonHoldPhase(ActionPhase.BUTTON_CHARGE);
		setDefaultPhaseLength(ActionPhase.BUTTON_CHARGE, 40);
		setDefaultPhaseLength(ActionPhase.PERFORM, 1);
		setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
	}

	protected static void createFlashEmitter(LivingEntity user, ParticleOptions particle) {
		if (!user.level().isClientSide()) {
			return;
		}
		// 1.16 PillarmanLightFlash: Hamon emitter at intensity 2 (19 emitters), silent
		CustomParticlesHelper.createHamonSparkParticlesEmitter(user, 2.0F, 0.0F, particle);
	}

	public static class LightFlashInstance extends EntityActionInstance {
		public LightFlashInstance(EntityActionType ability) {
			super(ability);
		}

		@Override
		public void onSetPhase(ActionPhase newPhase) {
			if (ability instanceof PillarmanLightFlashAbility flashAbility
					&& (newPhase == ActionPhase.BUTTON_CHARGE || newPhase == ActionPhase.PERFORM)) {
				userWalkSpeed = flashAbility.heldWalkSpeed;
				LivingEntity user = getPowerUser();
				if (user != null) {
					setBladesVisible(user, true);
				}
			}
			else {
				userWalkSpeed = 1.0F;
			}
		}

		@Override
		public void actionTick() {
			if (getPhase() == ActionPhase.BUTTON_CHARGE && level().isClientSide() && getPhaseTick() > 10) {
				LivingEntity user = getPowerUser();
				if (user != null) {
					var size = StandUserSize.power(user);
					double originY = user.getY() + 0.8D * size.visualScale();
					double spread = size.fxScale() / 4.0D;
					for (int i = 0; i <= 24; i++) {
						level().addParticle(ModParticles.LIGHT_SPARK.get(), true, user.getX(), originY, user.getZ(),
								(user.getRandom().nextDouble() - 0.5D) * spread,
								(user.getRandom().nextDouble() - 0.5D) * spread,
								(user.getRandom().nextDouble() - 0.5D) * spread);
					}
				}
			}
		}

		@Override
		public void actionPerformStart() {
			Level level = level();
			LivingEntity user = getPowerUser();
			if (user == null || !(ability instanceof PillarmanLightFlashAbility flashAbility)) {
				return;
			}
			float rangeScale = StandUserSize.power(user).rangeScale();
			float range = RANGE * rangeScale;
			if (level.isClientSide()) {
				createFlashEmitter(user, ModParticles.LIGHT_MODE_FLASH.get());
			}
			if (!level.isClientSide()) {
				Power<?> context = flashAbility.getUserPower(user);
				if (!flashAbility.consumeEnergy(context)) {
					forceStop();
					syncPhaseChanges();
					return;
				}
				Vec3 center = user.getBoundingBox().getCenter();
				AABB area = new AABB(center, center).inflate(range);
				double innerRangeSq = 25.0D * rangeScale * rangeScale;
				for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, area,
						entity -> entity != user && entity.isAlive() && entity.hasLineOfSight(user)
								&& !(entity instanceof StandEntity stand && user.is(stand.getUser())))) {
					if (PowerEffectImmunity.isImmune(entity, user, PowerClass.PLAYER_POWER,
							PillarmanPowerType.PILLAR_MAN_LIGHT_FLASH.getId(), Kind.STATE)) {
						continue;
					}
					int blindnessTicks = entity.distanceToSqr(user) < innerRangeSq ? 200 : 80;
					PowerEffectImmunity.runAfterPass(entity, Kind.STATE, () -> {
						entity.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, blindnessTicks, 0, true, true, false));
						if (!(entity instanceof Player) && !(entity instanceof StandEntity)) {
							entity.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 60, 0, true, true, false));
						}
					});
				}
				flashAbility.setPillarmanFixedCooldown(context, 80);
				if (context != null
						&& context.getDataForAbility(
								flashAbility) != null) {
					context.getDataForAbility(flashAbility)
							.syncOnUpdate(user);
				}
			}
			level.playSound(null, user, ModSoundEvents.AJA_STONE_BEAM.get(), user.getSoundSource(),
					(range + 16.0F) / 16.0F, 1.0F);
		}

		@Override
		public void onButtonStopHold() {
			if (getPhase() == ActionPhase.BUTTON_CHARGE && getPhaseTick() < HOLD_TO_FIRE_TICKS) {
				forceStop();
				syncPhaseChanges();
			}
		}

		@Override
		public void onActionCleared(EntityActionInstance newAction) {
			LivingEntity user = getPowerUser();
			if (user != null) {
				setBladesVisible(user, false);
			}
			userWalkSpeed = 1.0F;
		}
	}
}
