package rotp.addons.vampire_climb.ability;

import rotp.core.api.entity.SteeredMotion;
import rotp.core.api.entity.WallContact;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.impl.powers.vampirism.abilities.VampirismActionAbility;

import rotp.addons.vampire_climb.VampireClimbAddon;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class VampireWallClimbAbility
        extends VampirismActionAbility {
    public static final float BLOOD_COST_PER_TICK = 5.0F;
    public static final double VELOCITY_SCALE = 0.25D;

    public VampireWallClimbAbility(
            AbilityType<?> abilityType, AbilityId abilityId) {
        super(
                abilityType,
                abilityId,
                Integer.MAX_VALUE,
                0.0F,
                WallClimbInstance::new);
        setButtonHoldPhase(ActionPhase.PERFORM);
        setDefaultPhaseLength(ActionPhase.WINDUP, 0);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
    }

    @Override
    public String getResourceNamespace() {
        return VampireClimbAddon.MOD_ID;
    }

    @Override
    public ConditionCheck checkSpecificConditions(
            Power<?> context) {
        ConditionCheck check =
                super.checkSpecificConditions(context);
        if (!check.isPositive()) {
            return check;
        }
        LivingEntity user = context.getUser();
        if (user == null) {
            return ConditionCheck.NEGATIVE;
        }
        // The donor's resource gate and debit exempt Creative players.
        if (!isCreative(context)
                && !getVampirismData(context).hasBlood(user, BLOOD_COST_PER_TICK)) {
            return ConditionCheck.NEGATIVE;
        }
        if (!user.getMainHandItem().isEmpty()) {
            return ConditionCheck.createNegative("hand");
        }
        return WallContact.besideBody(user)
                ? ConditionCheck.POSITIVE
                : ConditionCheck.createNegative("wall");
    }

    @Override
    public boolean canContinueAction(EntityActionInstance action) {
        LivingEntity user =
                action != null ? action.getPowerUser() : null;
        if (user == null || !user.isAlive()) {
            return false;
        }
        Power<?> context = getUserPower(user);
        return context != null
                && isAbilityAvailable(context)
                && checkConditions(context).isPositive();
    }

    public static Vec3 climbVelocity(Vec3 lookAngle) {
        return lookAngle.scale(VELOCITY_SCALE);
    }

    public static final class WallClimbInstance
            extends EntityActionInstance {
        public WallClimbInstance(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionTick() {
            if (getPhase() != ActionPhase.PERFORM) {
                return;
            }
            LivingEntity user = getPowerUser();
            if (user == null) {
                return;
            }
            if (user.level().isClientSide()) {
                // off the wall it is the server that ends the climb, a little later
                if (!WallContact.besideBody(user)) {
                    return;
                }
            }
            else if (!(user instanceof Player player && player.getAbilities().instabuild)
                    && !consumeBlood(user, BLOOD_COST_PER_TICK)) {
                forceStop();
                syncPhaseChanges();
                return;
            }
            SteeredMotion.set(user, climbVelocity(user.getLookAngle()));
        }

        @Override
        public void onButtonStopHold() {
            forceStop();
        }

        @Override
        public boolean canBeCancelledInto(
                EntityActionType cancellingAbility) {
            return true;
        }
    }
}
