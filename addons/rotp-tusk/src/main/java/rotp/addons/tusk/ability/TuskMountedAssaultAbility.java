package rotp.addons.tusk.ability;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.time.TuskTimeStop;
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

public final class TuskMountedAssaultAbility extends EntityActionAbility {
    public static final String NAME = "tusk_mounted_assault";

    public TuskMountedAssaultAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, MountedAssaultAction::new);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        resolveLevelToUnlock(3);
    }

    @Override
    public boolean isAbilityAvailable(Power<?> power) {
        return TuskAddon.isAct4User(power.getUser()) && super.isAbilityAvailable(power);
    }

    @Override
    public boolean canUserSeeInStoppedTime(LivingEntity user, Power<?> power) {
        return TuskAddon.isTuskUser(user);
    }

    @Override
    public boolean canBeUsedInStoppedTime(Power<?> power) {
        return power != null && TuskTimeStop.powered(power.getUser());
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        LivingEntity user = power.getUser();
        TuskState state = TuskAddon.state(user);
        return ConditionCheck.noMessage(power instanceof StandPower standPower && standPower.isSummoned()
                && standPower.getSummonedStandEntity() instanceof TuskEntity stand && canStart(stand, user, state)
                && state.getNailCount() > 0);
    }

    public static boolean canStart(TuskEntity stand, LivingEntity user, TuskState state) {
        return user != null && state != null && stand.getAct() == TuskAddon.ACT_4 && stand.isAlive()
                && !stand.isManuallyControlled() && !stand.isNailAssaultBusy() && !user.isUsingItem()
                && !state.isChangingAct() && !state.isCharging() && !state.isShockwaving();
    }

    @Override
    public int getCooldown(Power<?> power, int ticksHeld) {
        return power instanceof StandPower standPower && !standPower.isUserCreative()
                && !PlayerClientBroadcastedSettings.isNoStandAbilityCooldownEnabled(standPower)
                ? TuskConfig.assaultCooldownTicks(1) : 0;
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod method) {
        return false;
    }

    public static Vec3 muzzle(LivingEntity user) {
        Vec3 eye = user.getEyePosition();
        Vec3 forward = user.getLookAngle();
        Vec3 right = Vec3.directionFromRotation(0.0F, user.getYRot() + 90.0F);
        Vec3 tip = eye.add(forward.scale(0.92)).add(right.cross(forward).normalize().scale(-0.3));
        BlockHitResult obstruction = user.level().clip(new ClipContext(eye, tip, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, user));
        return obstruction.getType() == HitResult.Type.BLOCK
                ? obstruction.getLocation().subtract(tip.subtract(eye).normalize().scale(0.02)) : tip;
    }

    private static final class MountedAssaultAction extends EntityActionInstance {
        private MountedAssaultAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            LivingEntity user = getPerformer();
            if (!user.level().isClientSide()) {
                StandPower power = StandPower.get(user);
                if (power != null && power.getSummonedStandEntity() instanceof TuskEntity stand
                        && stand.beginMountedAssault()) {
                    ((TuskMountedAssaultAbility) ability).setCooldownOnUse(power);
                }
            }
        }
    }
}
