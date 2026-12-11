package rotp.addons.thefool;

import rotp.addons.thefool.sand.SandUtil;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;

/** The core heavy punch that will not start without its 20 sand (the donor's setTask refusal); TheFoolEntity takes it. */
public final class FoolHeavyPunchAbility extends StandEntityHeavyPunchAbility {
    public FoolHeavyPunchAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck check = super.checkSpecificConditions(context);
        if (!check.isPositive() || context.getUser() == null) {
            return check;
        }
        return ConditionCheck.noMessage(SandUtil.requireSand(context.getUser(), TheFoolConfig.COMMON.costHeavyPunch.get()).isPositive());
    }
}
