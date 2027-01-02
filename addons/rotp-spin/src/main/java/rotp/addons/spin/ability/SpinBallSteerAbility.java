package rotp.addons.spin.ability;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.spin.config.SpinConfig;
import rotp.addons.spin.entity.SteelBallEntity;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;

public final class SpinBallSteerAbility extends SpinActionAbility {
    public SpinBallSteerAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, 3, SteerAction::new);
        setButtonHoldPhase(ActionPhase.PERFORM);
        setDefaultPhaseLength(ActionPhase.WINDUP, 0);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck check = super.checkSpecificConditions(context);
        return check.isPositive() ? ballCondition(context.getUser()) : check;
    }

    @Override
    protected ConditionCheck checkHeldSpecificConditions(EntityActionInstance action, Power<?> context) {
        return ballCondition(context.getUser());
    }

    private static ConditionCheck ballCondition(LivingEntity user) {
        if (user == null || user.isSpectator()) {
            return ConditionCheck.NEGATIVE;
        }
        SteelBallEntity ball = target(user);
        if (ball == null) {
            return ConditionCheck.createNegative("rotp_spin.no_ball_in_flight");
        }
        return hasEnergy(user, cost(ball)) ? ConditionCheck.POSITIVE : ConditionCheck.createNegative("no_energy_spin");
    }

    @Nullable
    private static SteelBallEntity target(LivingEntity user) {
        double range = SpinConfig.STEER_SEARCH_RANGE.get();
        SteelBallEntity flight = SteelBallEntity.findSteerable(user, range);
        return flight != null ? flight : SteelBallEntity.findRecallable(user, range);
    }

    private static double cost(SteelBallEntity ball) {
        return SpinConfig.STEER_ENERGY_PER_TICK.get() + (ball.canBeRecalled() ? SpinConfig.BALL_SPIN_COST.get() : 0);
    }

    public static final class SteerAction extends EntityActionInstance {
        public SteerAction(EntityActionType type) {
            super(type);
        }

        @Override
        public void actionTick() {
            if (!(level() instanceof ServerLevel) || getPhase() != ActionPhase.PERFORM) {
                return;
            }
            LivingEntity user = getPowerUser();
            SteelBallEntity ball = user != null ? target(user) : null;
            if (ball == null || !spend(user, cost(ball))) {
                forceStop();
                syncPhaseChanges();
                return;
            }
            if (ball.canBeRecalled()) {
                ball.respinAndReturn();
            }
            else {
                Vec3 aim = user.getEyePosition().add(user.getLookAngle().scale(SpinConfig.STEER_AIM_DISTANCE.get()));
                ball.steerTowards(aim);
            }
        }

        @Override
        public void onButtonStopHold() {
            forceStop();
            syncPhaseChanges();
        }
    }
}
