package rotp.addons.tusk.ability;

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
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        return ConditionCheck.noMessage(power instanceof StandPower standPower && standPower.isSummoned()
                && standPower.getSummonedStandEntity() instanceof TuskEntity stand && canStart(stand));
    }

    public static boolean canStart(TuskEntity stand) {
        LivingEntity user = stand.getUser();
        TuskState state = TuskAddon.state(user);
        return user != null && user.isAlive() && state != null && stand.isAlive() && stand.getAct() == TuskAddon.ACT_4
                && !stand.isManuallyControlled() && !stand.isNailAssaultBusy() && !user.isUsingItem()
                && user.getVehicle() instanceof LivingEntity mount && mount.isAlive()
                && state.isInfiniteSpinning() && state.getCavalrySpin() > 0
                && !state.isChangingAct() && !state.isCharging() && !state.isShockwaving() && !state.holes().active();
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
        // The Execution's own rearing breaks the gallop before this shot; it homes with the Golden Spin it started with.
        nail.setInfiniteNail(true, stand.executionSpinEligible(), ExecutionShot.camera(user, SHOT_TICK));
        nail.setExecutionNail(true, stand.executionSpinEligible());
        nail.setPos(ExecutionShot.muzzle(user, SHOT_TICK));
        Vec3 direction = ExecutionShot.direction(user, nail.position(), SHOT_TICK);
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
                if (power != null && power.getSummonedStandEntity() instanceof TuskEntity stand
                        && stand.beginExecution()) {
                    ((TuskExecutionAbility) ability).setCooldownOnUse(power);
                }
            }
        }
    }
}
