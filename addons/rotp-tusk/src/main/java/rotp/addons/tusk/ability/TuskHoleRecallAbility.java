package rotp.addons.tusk.ability;

import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.state.HoleRecall;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;

public final class TuskHoleRecallAbility extends EntityActionAbility {
    public TuskHoleRecallAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, RecallAction::new);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        resolveLevelToUnlock(2);
    }

    @Override
    public boolean isAbilityAvailable(Power<?> power) {
        return TuskAddon.act(power.getUser()) == TuskAddon.ACT_3 && super.isAbilityAvailable(power);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        return ConditionCheck.noMessage(power instanceof StandPower stand && stand.isSummoned()
                && HoleRecall.selected(power.getUser()) != null);
    }

    private static final class RecallAction extends EntityActionInstance {
        private RecallAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            if (!getPerformer().level().isClientSide()) {
                HoleRecall.recall(getPerformer());
            }
        }
    }
}
