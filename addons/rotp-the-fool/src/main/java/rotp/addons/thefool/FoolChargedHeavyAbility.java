package rotp.addons.thefool;

import rotp.addons.thefool.sand.SandUtil;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchChargedAbility;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;

/**
 * The core's shared charged heavy punch, which every standard humanoid moveset carries; the donor had none. It is a heavy punch,
 * so it costs what the donor's heavy punch cost and will not start without it.
 */
public final class FoolChargedHeavyAbility extends StandEntityHeavyPunchChargedAbility {
    public FoolChargedHeavyAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId);
        // as the heavy punch it charges: the donor's heavy punch unlocked at Resolve 1
        resolveLevelToUnlock(1);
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
