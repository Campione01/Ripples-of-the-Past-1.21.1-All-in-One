package rotp.addons.chocolatedisco;

import net.minecraft.world.entity.LivingEntity;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;

final class SelectGrid extends EntityActionAbility {
    SelectGrid(AbilityType<?> type, AbilityId id) {
        super(type, id, SelectAction::new);
        setDefaultPhaseLength(ActionPhase.WINDUP, 3);
        setButtonHoldPhase(ActionPhase.PERFORM);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 3);
        cooldown(2);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        return DiscoCommand.summoned(power);
    }

    private static final class SelectAction extends EntityActionInstance {
        SelectAction(EntityActionType type) {
            super(type);
        }

        @Override
        public void onActionSet(EntityActionInstance previous) {
            if (level().isClientSide()) return;
            LivingEntity user = getPowerUser();
            DiscoGrid grid = DiscoView.grid(user);
            if (grid != null) {
                grid.beginSelection();
                grid.aimCell(true);
            }
        }

        @Override
        public void actionTick() {
            if (getPhase() == ActionPhase.PERFORM && !level().isClientSide()) {
                DiscoGrid grid = DiscoView.grid(getPowerUser());
                if (grid != null) grid.aimCell(false);
            }
        }

        @Override
        public void onButtonStopHold() {
            if (getPhase() != ActionPhase.RECOVERY) {
                setPhaseStart(ActionPhase.RECOVERY);
                syncPhaseChanges();
                DiscoGrid grid = level().isClientSide() ? null : DiscoView.grid(getPowerUser());
                if (grid != null) grid.releaseSelection();
            }
        }

        @Override
        public void onActionCleared(EntityActionInstance next) {
            if (!level().isClientSide()) {
                DiscoGrid grid = DiscoView.grid(getPowerUser());
                if (grid != null) grid.endSelection();
            }
        }
    }
}
