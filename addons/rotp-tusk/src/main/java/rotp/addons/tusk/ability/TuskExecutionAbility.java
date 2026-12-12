package rotp.addons.tusk.ability;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.util.ExecutionShot;
import rotp.core.config.client.PlayerClientBroadcastedSettings;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;

public final class TuskExecutionAbility extends EntityActionAbility {
    public static final String NAME = "tusk_execution";
    public static final int SHOT_TICK = 54;
    public static final int INTRO_TICKS = 79;

    public TuskExecutionAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, ExecutionAction::new);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        resolveLevelToUnlock(3);
    }

    @Override
    public boolean isAbilityAvailable(Power<?> power) {
        return TuskAddon.isAct4User(power.getUser()) && super.isAbilityAvailable(power);
    }

    @Override
    public ConditionCheck checkConditions(Power<?> power) {
        ConditionCheck result = super.checkConditions(power);
        if (result != ConditionCheck.NEGATIVE) {
            return result;
        }
        return getHeldCooldownSets(power) >= 0
                ? ConditionCheck.createNegative(Component.translatable("rotp_t.execution.cooldown"))
                : ConditionCheck.createNegative(Component.translatable("rotp_t.execution.action_blocked"));
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        return power instanceof StandPower standPower && standPower.isSummoned()
                && standPower.getSummonedStandEntity() instanceof TuskEntity stand
                ? startConditions(stand) : ConditionCheck.createNegative(Component.translatable("rotp_t.execution.needs_stand"));
    }

    public static boolean canStart(TuskEntity stand) {
        return startConditions(stand).isPositive();
    }

    private static ConditionCheck startConditions(TuskEntity stand) {
        LivingEntity user = stand.getUser();
        TuskState state = TuskAddon.state(user);
        if (user == null || !user.isAlive() || state == null || !stand.isAlive() || stand.getAct() != TuskAddon.ACT_4) {
            return ConditionCheck.createNegative(Component.translatable("rotp_t.execution.needs_stand"));
        }
        if (stand.isNailAssaultBusy()) {
            return ConditionCheck.createNegative(Component.translatable("rotp_t.execution.assault_busy"));
        }
        if (stand.isManuallyControlled()) {
            return ConditionCheck.createNegative(Component.translatable("rotp_t.execution.manual_control"));
        }
        if (user.isUsingItem() || state.isChangingAct() || state.isCharging() || state.isShockwaving() || state.holes().active()) {
            return ConditionCheck.createNegative(Component.translatable("rotp_t.execution.action_blocked"));
        }
        if (!(user.getVehicle() instanceof LivingEntity mount) || !mount.isAlive()) {
            return ConditionCheck.createNegative(Component.translatable("rotp_t.execution.needs_mount"));
        }
        if (!state.isInfiniteSpinning()) {
            return ConditionCheck.createNegative(Component.translatable("rotp_t.execution.needs_full_spin"));
        }
        return ConditionCheck.POSITIVE;
    }

    @Override
    public int getCooldown(Power<?> power, int ticksHeld) {
        return power instanceof StandPower standPower && !standPower.isUserCreative()
                && !PlayerClientBroadcastedSettings.isNoStandAbilityCooldownEnabled(standPower)
                ? TuskConfig.assaultCooldownTicks(2) : 0;
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod method) {
        return false;
    }

    public static void fire(TuskEntity stand, LivingEntity user, ServerLevel level) {
        NailEntity nail = new NailEntity(user, level);
        nail.setPointShot(true);
        nail.setChargeTicks(Act2Nails.FULL_CHARGE);
        // Execution paid at the start of the windup. The shot homes with that snapshot.
        ExecutionShot.Aim aim = ExecutionShot.aim(user, SHOT_TICK);
        nail.prepareExecution(stand.executionSpinEligible(), aim);
        nail.setPos(ExecutionShot.muzzle(user, SHOT_TICK));
        Vec3 direction = aim.direction(user, nail.position());
        nail.shoot(direction.x, direction.y, direction.z, Act2Nails.speed(Act2Nails.FULL_CHARGE), 0.0F);
        if (level.addFreshEntity(nail) && !nail.isRemoved()) {
            stand.attachNailCarrier(nail);
            level.playSound(null, nail.getX(), nail.getY(), nail.getZ(), TuskAddon.ACT2_SHOOT.get(),
                    user.getSoundSource(), 1.0F, 1.0F);
        }
    }

    private static final class ExecutionAction extends EntityActionInstance {
        private ExecutionAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            LivingEntity user = getPerformer();
            if (!user.level().isClientSide()) {
                StandPower power = StandPower.get(user);
                TuskExecutionAbility execution = (TuskExecutionAbility) ability;
                if (power != null && power.getSummonedStandEntity() instanceof TuskEntity stand && stand.beginExecution()) {
                    execution.setCooldownOnUse(power);
                } else {
                    ConditionCheck.sendActionFailedMessage(execution, execution.checkSpecificConditions(power), user);
                }
            }
        }
    }
}
