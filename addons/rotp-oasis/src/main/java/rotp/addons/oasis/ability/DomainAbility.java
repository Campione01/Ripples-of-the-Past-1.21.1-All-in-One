package rotp.addons.oasis.ability;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.ground.Domain;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.type.EntityActionType;

/** Turns a great square of land into soft ground. Pressed again it ends it, and only then the cooldown begins. */
public final class DomainAbility extends ChargedOasisAbility {
    public DomainAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, Open::new, OasisSpec.DOMAIN_CHARGE_TICKS, 1, OasisSpec.DOMAIN_RECOVERY_TICKS,
                OasisSpec.DOMAIN_STAMINA, OasisSpec.DOMAIN_COOLDOWN_TICKS);
    }

    @Override
    protected ConditionCheck checkWearer(OasisControllerEntity stand, LivingEntity wearer) {
        return ConditionCheck.noMessage(Domain.middleUnder(wearer) != null);
    }

    @Override
    protected boolean isPressedToEnd(OasisControllerEntity stand) {
        return stand.hasDomain();
    }

    @Override
    protected boolean coolsDownAsItGoesOff() {
        return false;
    }

    private static final class Open extends Charged {
        Open(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionTick() {
            if (!level().isClientSide() && getPhase() == ActionPhase.BUTTON_CHARGE
                    && getPerformer() instanceof OasisControllerEntity stand && stand.hasDomain()) {
                stand.closeDomain();
                forceStop();
            }
        }

        @Override
        protected void goOff(OasisControllerEntity stand, LivingEntity wearer) {
            stand.openDomain();
        }
    }
}
