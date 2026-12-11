package rotp.addons.twoh;

import javax.annotation.Nullable;

import net.minecraft.world.level.Level;

import rotp.core.impl.stands.theworld.TheWorldBarrageAbility;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.util.functions.JojoModUtil;

final class TwohBarrageAbility extends TheWorldBarrageAbility {
    TwohBarrageAbility(AbilityType<?> type, AbilityId id) {
        super(type, id);
        createActionObj = BarrageAction::new;
    }

    private static final class BarrageAction extends TheWorldBarrage {
        private boolean acceptedShout;
        private boolean naturalCompletion;

        BarrageAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void onActionSet(@Nullable EntityActionInstance previous) {
            super.onActionSet(previous);
            acceptedShout = !level().isClientSide() && isStandCrySuppressed();
        }

        @Override
        public void actionTick() {
            // The inherited barrage checks a live hold limit on its server tick.
            naturalCompletion = acceptedShout && getPhase() == ActionPhase.PERFORM
                    && getPerformer() instanceof StandEntity stand
                    && curPhaseTick + getTicksHeldInSummonLock() >= getHoldDurationMax(stand);
            try {
                super.actionTick();
            } finally {
                naturalCompletion = false;
            }
        }

        @Override
        public void startRecovery() {
            finishShout();
            super.startRecovery();
        }

        @Override
        public void onActionCleared(@Nullable EntityActionInstance next) {
            if (next != this) {
                finishShout();
            }
            super.onActionCleared(next);
        }

        @Override
        protected ActionTarget getPunchTarget(StandEntity stand) {
            return TwohFistPunches.supplementTarget(stand, super.getPunchTarget(stand));
        }

        @Override
        protected void hitEntity(ActionTarget target, Level level, StandEntity stand) {
            var entity = target.getMainEntity();
            if (entity == null || !TwohFistErasure.entityHit(stand, entity)) {
                super.hitEntity(target, level, stand);
            }
        }

        @Override
        protected void hitBlock(ActionTarget target, Level level, StandEntity stand) {
            if (!TwohFistErasure.blockHit(stand, target.getBlockPos())) {
                super.hitBlock(target, level, stand);
            }
        }

        private void finishShout() {
            if (!acceptedShout) {
                return;
            }
            acceptedShout = false;
            if (!naturalCompletion && getPowerUser() != null) {
                JojoModUtil.stopVoiceLine(getPowerUser(), TheWorldOverHeavenAddon.sound("barrage_voice"));
            }
        }
    }
}
