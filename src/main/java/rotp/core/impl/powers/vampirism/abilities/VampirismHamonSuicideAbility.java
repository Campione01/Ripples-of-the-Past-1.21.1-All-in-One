package rotp.core.impl.powers.vampirism.abilities;

import rotp.core.api.hamon.UndeadHamonBurn;
import rotp.core.client.sound.ClientsideSoundsHelper;
import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.util.functions.JojoModUtil;
import rotp.core.impl.powers.hamon.abilities.HamonBreathAbility;
import rotp.core.impl.powers.hamon.sunburst.SunburstBody;
import rotp.core.impl.powers.vampirism.VampirismData;

import javax.annotation.Nullable;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * A vampire who once knew Hamon breathes it on purpose. The breath does to his body what any undead body's own Hamon does
 * (SunburstState): held to the end, it burns him open and bursts him, which also ends this action.
 */
public class VampirismHamonSuicideAbility extends VampirismActionAbility {
	private static final int HOLD_TO_BURST_TICKS = SunburstBody.VAMPIRE.breathTicks();

	public VampirismHamonSuicideAbility(AbilityType<?> abilityType, AbilityId abilityId) {
		super(abilityType, abilityId, Integer.MAX_VALUE, 0.0F, HamonSuicideInstance::new);
		setDefaultPhaseLength(ActionPhase.WINDUP, HOLD_TO_BURST_TICKS);
		setDefaultPhaseLength(ActionPhase.PERFORM, 1);
		setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
		setIgnoresPerformerStun();
	}

	@Override
	protected float getWindupHoldToFireIndicatorLength() {
		return HOLD_TO_BURST_TICKS;
	}

	@Override
	public boolean isActionHeld(EntityActionInstance action) {
		return action.getPhase() == ActionPhase.WINDUP || super.isActionHeld(action);
	}

	@Override
	protected boolean requiresVampireFullPower() {
		return false;
	}

	@Override
	public boolean isAbilityAvailable(Power<?> context) {
		return super.isAbilityAvailable(context) && isVampireHamonUser(context);
	}

	@Override
	public ConditionCheck checkSpecificConditions(Power<?> context) {
		ConditionCheck check = super.checkSpecificConditions(context);
		if (!check.isPositive()) {
			return check;
		}
		return isVampireHamonUser(context) && SunburstBody.of(context.getUser()) != null
				? ConditionCheck.POSITIVE : ConditionCheck.NEGATIVE;
	}

	private static boolean isVampireHamonUser(Power<?> context) {
		VampirismData data = getVampirismData(context);
		return data != null && data.isVampireHamonUser();
	}

	public static class HamonSuicideInstance extends EntityActionInstance {
		public HamonSuicideInstance(EntityActionType ability) {
			super(ability);
		}

		// a body that was partly open bursts sooner, one still held at the full length goes on burning
		@Override
		protected boolean shouldHoldPhaseAtEnd() {
			return getPhase() == ActionPhase.WINDUP;
		}

		@Override
		public void onSetPhase(ActionPhase newPhase) {
			super.onSetPhase(newPhase);
			if (newPhase == ActionPhase.WINDUP && level().isClientSide()) {
				LivingEntity user = getPowerUser();
				if (user != null) {
					// 1.16 HamonEnergySound: follows the blood bar while held, then -0.1 per tick
					ClientsideSoundsHelper.playLoopingActionSound(ModSoundEvents.HAMON_CONCENTRATION.get(), user,
							this, ActionPhase.WINDUP, 1.0F, 1.0F, 0, HamonBreathAbility.BREATH_SOUND_FADE_STEP,
							() -> bloodSoundVolume());
				}
			}
		}

		public float bloodSoundVolume() {
			LivingEntity user = getPowerUser();
			return VampirismHamonSuicideAbility.bloodSoundVolume(user != null ? getVampirismData(user, this) : null, user);
		}

		@Override
		public void actionTick() {
			if (getPhase() != ActionPhase.WINDUP) {
				return;
			}
			LivingEntity user = getPowerUser();
			if (user == null || level().isClientSide()) {
				return;
			}
			if (getPhaseTick() < 1.0F) {
				VampirismData data = getVampirismData(user, this);
				String character = data != null ? data.getPrevHamonCharacter() : "";
				DeferredHolder<SoundEvent, SoundEvent> breath = breathSound(character);
				if (breath != null) {
					JojoModUtil.sayVoiceLine(user, breath.get());
				}
			}
			UndeadHamonBurn.breathe(user);
		}

		@Override
		public void onButtonStopHold() {
			if (getPhase() == ActionPhase.WINDUP) {
				forceStop();
			}
		}
	}

	// 1.16 HamonEnergySound for a vampire: blood / max blood (at least 1); 1 with no vampirism data
	public static float bloodSoundVolume(@Nullable VampirismData data, @Nullable LivingEntity user) {
		if (data == null || user == null) {
			return 1.0F;
		}
		return Mth.clamp(data.getBloodLevel() / Math.max(data.getMaxBlood(user), 1.0F), 0.0F, 1.0F);
	}

	private static DeferredHolder<SoundEvent, SoundEvent> breathSound(String character) {
		return switch (character) {
		case "jonathan" -> ModSoundEvents.BREATH_JONATHAN;
		case "zeppeli" -> ModSoundEvents.BREATH_ZEPPELI;
		case "joseph" -> ModSoundEvents.BREATH_JOSEPH;
		case "caesar" -> ModSoundEvents.BREATH_CAESAR;
		case "lisa_lisa" -> ModSoundEvents.BREATH_LISA_LISA;
		default -> null;
		};
	}
}
