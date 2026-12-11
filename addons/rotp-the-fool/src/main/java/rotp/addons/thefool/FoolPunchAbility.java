package rotp.addons.thefool;

import rotp.addons.thefool.sand.SandUtil;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;

/** The core light punch that will not start without the sand it costs (the donor's setTask refusal); TheFoolEntity takes it. */
public final class FoolPunchAbility extends StandEntityPunchAbility {
    public FoolPunchAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck check = super.checkSpecificConditions(context);
        if (!check.isPositive() || context.getUser() == null) {
            return check;
        }
        return ConditionCheck.noMessage(SandUtil.requireSand(context.getUser(), TheFoolConfig.COMMON.costPunch.get()).isPositive());
    }
}
