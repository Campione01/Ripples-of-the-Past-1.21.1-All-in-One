package rotp.addons.oasis.ability;

import rotp.core.impl.stands._entitybase.StandEntityBlockAbility;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;

/**
 * The wearer's own arms held before them. It blocks as the guard of any other Stand; who strikes them is melted
 * ({@link rotp.addons.oasis.melt.MeltSteps}).
 */
public final class OasisGuardAbility extends StandEntityBlockAbility {
    public OasisGuardAbility(AbilityType<?> type, AbilityId id) {
        super(type, id);
        // as OasisPunchAbility
        standArmsForm(AutoSummonMode.DISABLED);
    }
}
