package rotp.core.impl.powers.pillarman.abilities;

import rotp.core.api.power.NightVisionAbility;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;

/** A Pillar Man of the first stage does not see in the dark yet. */
public class PillarmanNightVisionAbility extends NightVisionAbility {
	public PillarmanNightVisionAbility(AbilityType<?> abilityType, AbilityId abilityId) {
		super(abilityType, abilityId);
	}

	@Override
	public boolean isAbilityUnlocked(Power<?> context) {
		return super.isAbilityUnlocked(context) && context.getCurTypeData() instanceof PillarmanData pillarMan
				&& pillarMan.getEvolutionStage() >= PillarmanData.NIGHT_VISION_STAGE;
	}
}
