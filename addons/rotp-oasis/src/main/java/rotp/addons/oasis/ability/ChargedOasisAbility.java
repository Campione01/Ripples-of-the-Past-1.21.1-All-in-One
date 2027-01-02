package rotp.addons.oasis.ability;

import java.util.function.Function;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

/** A move whose key is held until it goes off. Letting go earlier costs nothing; stamina and cooldown are taken as it goes off. */
public abstract class ChargedOasisAbility extends StandEntityAbility {
    private final float stamina;

    protected ChargedOasisAbility(AbilityType<?> type, AbilityId id, Function<EntityActionType, EntityActionInstance> action,
            int chargeTicks, int performTicks, int recoveryTicks, float stamina, int cooldownTicks) {
        super(type, id, action::apply);
        this.stamina = stamina;
        setDefaultPhaseLength(ActionPhase.BUTTON_CHARGE, chargeTicks);
        setDefaultPhaseLength(ActionPhase.WINDUP, 0);
        setDefaultPhaseLength(ActionPhase.PERFORM, performTicks);
        setDefaultPhaseLength(ActionPhase.RECOVERY, recoveryTicks);
        cooldown(cooldownTicks);
    }

    @Override
    public float getStaminaCost(Power<?> context) {
        return stamina;
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod inputMethod) {
        return false;
    }

    @Override
    protected final ConditionCheck checkStandEntityConditions(StandPower power, StandEntity stand) {
        ConditionCheck check = super.checkStandEntityConditions(power, stand);
        if (!check.isPositive()) {
            return check;
        }
        LivingEntity wearer = power.getUser();
        if (!(stand instanceof OasisControllerEntity oasis) || wearer == null || OasisAddon.controller(wearer) != oasis) {
            return ConditionCheck.NEGATIVE;
        }
        if (isPressedToEnd(oasis)) {
            return ConditionCheck.POSITIVE;
        }
        check = checkWearer(oasis, wearer);
        return check.isPositive() ? StandAbilityStamina.check(this, power, stamina, false) : check;
    }

    /** What the move asks of the place its wearer is in; asked at the press and as it goes off. */
    protected ConditionCheck checkWearer(OasisControllerEntity stand, LivingEntity wearer) {
        return ConditionCheck.POSITIVE;
    }

    /** Whether what the move has opened is there still, so that a press ends it and is free. */
    protected boolean isPressedToEnd(OasisControllerEntity stand) {
        return false;
    }

    /** Whether the cooldown begins as the move goes off; else whoever ends it has it begin. */
    protected boolean coolsDownAsItGoesOff() {
        return true;
    }

    /** The held key of such a move and what it does as it goes off. */
    protected abstract static class Charged extends EntityActionInstance {
        protected Charged(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void onButtonStopHold() {
            if (getPhase() == ActionPhase.BUTTON_CHARGE) {
                forceStop();
            }
        }

        @Override
        public final void actionPerformStart() {
            LivingEntity wearer = getPowerUser();
            if (level().isClientSide() || wearer == null || !(getPerformer() instanceof OasisControllerEntity stand)
                    || !(ability instanceof ChargedOasisAbility move) || !stand.isWorn()) {
                return;
            }
            StandPower power = StandPower.get(wearer);
            if (!move.checkWearer(stand, wearer).isPositive() || !findsItsTarget(stand, wearer)
                    || !StandAbilityStamina.consumeOrMessage(ability, power, wearer, move.stamina)) {
                forceStop();
                return;
            }
            if (move.coolsDownAsItGoesOff()) {
                move.setCooldownOnUse(power);
            }
            goOff(stand, wearer);
        }

        /** Server: whether there is somebody for it, asked before it is paid for. */
        protected boolean findsItsTarget(OasisControllerEntity stand, LivingEntity wearer) {
            return true;
        }

        /** Server: it is paid for. */
        protected abstract void goOff(OasisControllerEntity stand, LivingEntity wearer);
    }
}
