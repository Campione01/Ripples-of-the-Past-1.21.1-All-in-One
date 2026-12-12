package rotp.addons.d4c.ability;

import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;

/** Compatibility factory for legacy configurations that reference the retired ability type. */
public final class D4CSaintCorpseXrayAbility extends Ability {
    public D4CSaintCorpseXrayAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId);
    }

    @Override
    public boolean addToControlSchemeEditing() {
        return false;
    }

    @Override
    public boolean endsOtherHoldOnPress() {
        return false;
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        return ConditionCheck.NEGATIVE;
    }
}
