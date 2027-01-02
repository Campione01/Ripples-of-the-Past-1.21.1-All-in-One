package rotp.core.impl.powers.pillarman.abilities;

import rotp.core.api.stand.StandUserSize;
import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.impl.powers.pillarman.PillarmanDivineSandstormEntity;
import rotp.core.impl.powers.pillarman.PillarmanMode;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

public class PillarmanSmallSandstormAbility extends PillarmanActionAbility {

	public PillarmanSmallSandstormAbility(AbilityType<?> abilityType, AbilityId abilityId) {
		super(abilityType, abilityId, -1, PillarmanMode.WIND, false, 20.0F, SmallSandstormInstance::new);
		setDefaultPhaseLength(ActionPhase.WINDUP, 0);
		setDefaultPhaseLength(ActionPhase.PERFORM, 1);
		setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
		// 1.16 swingHand() without withUserPunch: performing it resets the attack strength.
		setResetsAttackStrengthOnPerform();
	}

	public static class SmallSandstormInstance extends EntityActionInstance {
		private boolean paid;

		public SmallSandstormInstance(EntityActionType ability) {
			super(ability);
		}

		@Override
		public void fromBuf(FriendlyByteBuf buf) {
			// A server replay copies an already paid click.
			paid = true;
		}

		@Override
		public void onActionSet(EntityActionInstance prevAction) {
			if (level().isClientSide() || paid) {
				return;
			}
			// Pay before the action is sent. Its perform resets attack strength on both sides.
			LivingEntity user = getPowerUser();
			if (user == null || !(ability instanceof PillarmanSmallSandstormAbility sandstorm)
					|| !sandstorm.consumeEnergy(sandstorm.getUserPower(user))) {
				forceStop();
				return;
			}
			paid = true;
		}

		@Override
		public void actionPerformStart() {
			Level level = level();
			if (level.isClientSide() || !(ability instanceof PillarmanSmallSandstormAbility sandstormAbility)) {
				return;
			}
			LivingEntity user = getPowerUser();
			if (user == null) {
				return;
			}
			Power<?> context = sandstormAbility.getUserPower(user);
			user.swing(InteractionHand.MAIN_HAND, true);
			var size = StandUserSize.power(user);
			PillarmanDivineSandstormEntity sandstormWave = new PillarmanDivineSandstormEntity(level, user, 0)
					.setAtmospheric(false)
					.setRadius(1.5F * size.moveSizeScale())
					.setDamage(6.0F * size.statScale())
					.setDuration(40);
			sandstormWave.shootFromRotation(user, 1.5F, 1.0F);
			level.addFreshEntity(sandstormWave);
			level.playSound(null, user.getX(), user.getY(), user.getZ(),
					ModSoundEvents.MAGICIANS_RED_FIRE_BLAST.get(), SoundSource.AMBIENT, 0.2F, 1.0F);
			sandstormAbility.setPillarmanFixedCooldown(context, 10);
			if (context != null
					&& context.getDataForAbility(
							sandstormAbility) != null) {
				context.getDataForAbility(sandstormAbility)
						.syncOnUpdate(user);
			}
		}
	}
}
