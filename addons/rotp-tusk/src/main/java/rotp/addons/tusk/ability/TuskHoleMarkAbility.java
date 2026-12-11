package rotp.addons.tusk.ability;

import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.state.TuskState;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;

public final class TuskHoleMarkAbility extends EntityActionAbility {
    public TuskHoleMarkAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, MarkAction::new);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        resolveLevelToUnlock(1);
    }

    @Override
    public boolean isAbilityAvailable(Power<?> power) {
        return TuskAddon.act(power.getUser()) > TuskAddon.ACT_1 && super.isAbilityAvailable(power);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        TuskState state = TuskAddon.state(power.getUser());
        return ConditionCheck.noMessage(state != null && state.getAct() > TuskAddon.ACT_1
                && power instanceof StandPower stand && stand.isSummoned() && !state.isChangingAct()
                && (state.holeMark().active() || state.holeMark().selected() != null));
    }

    private static final class MarkAction extends EntityActionInstance {
        private MarkAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            if (!getPerformer().level().isClientSide()) {
                TuskAddon.state(getPerformer()).holeMark().toggle();
            }
        }
    }
}
