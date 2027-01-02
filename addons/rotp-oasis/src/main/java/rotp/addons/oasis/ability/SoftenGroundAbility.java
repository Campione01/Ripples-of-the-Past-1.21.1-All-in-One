package rotp.addons.oasis.ability;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.ground.Sunken;
import rotp.addons.oasis.ground.SunkenBodies;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

/** Turns the ground round the wearer soft, and hard again. */
public final class SoftenGroundAbility extends StandEntityAbility {
    public SoftenGroundAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, Switch::new);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
        cooldown(OasisSpec.SOFTEN_COOLDOWN_TICKS);
    }

    @Override
    public float getStaminaCost(Power<?> context) {
        return OasisSpec.SOFTEN_STAMINA;
    }

    // Ground of his own would take him out of the hand that holds him.
    @Override
    protected ConditionCheck checkStandEntityConditions(StandPower power, StandEntity stand) {
        ConditionCheck check = super.checkStandEntityConditions(power, stand);
        if (!check.isPositive()) {
            return check;
        }
        LivingEntity wearer = power.getUser();
        if (wearer != null && Sunken.find(wearer) instanceof Sunken sunken && sunken.way() == Sunken.Way.HELD) {
            return ConditionCheck.NEGATIVE;
        }
        return stand instanceof OasisControllerEntity oasis && !oasis.isGroundSoft()
                ? StandAbilityStamina.check(this, power, OasisSpec.SOFTEN_STAMINA, false) : check;
    }

    private static final class Switch extends EntityActionInstance {
        Switch(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            if (level().isClientSide() || !(getPerformer() instanceof OasisControllerEntity stand) || !stand.isWorn()) {
                return;
            }
            if (stand.isGroundSoft()) {
                stand.harden();
            }
            else if (!SunkenBodies.isHeld(getPowerUser()) && StandAbilityStamina.consumeOrMessage(ability, StandPower.get(getPowerUser()), getPowerUser(), OasisSpec.SOFTEN_STAMINA)) {
                stand.soften();
            }
        }
    }
}
