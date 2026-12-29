package rotp.addons.oasis.ability;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

/** An ear to the ground for as long as the key is held. In the ground he hears without it. */
public final class ListenAbility extends StandEntityAbility {
    public ListenAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, Listen::new);
        setButtonHoldPhase(ActionPhase.PERFORM);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
    }

    @Override
    public float getStaminaCost(Power<?> context) {
        return OasisSpec.LISTEN_STAMINA_PER_TICK;
    }

    private static final class Listen extends EntityActionInstance {
        Listen(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionTick() {
            if (level().isClientSide() || getPhase() != ActionPhase.PERFORM) {
                return;
            }
            LivingEntity wearer = getPowerUser();
            StandPower power = wearer != null ? StandPower.get(wearer) : null;
            if (power == null || !(getPerformer() instanceof OasisControllerEntity stand) || !stand.isWorn()
                    || !StandAbilityStamina.consume(ability, power, OasisSpec.LISTEN_STAMINA_PER_TICK, true)) {
                startRecovery();
            }
        }

        @Override
        public void onButtonStopHold() {
            startRecovery();
        }

        @Override
        public boolean isHoldTypeStandAction() {
            return true;
        }

        @Override
        public boolean canBeCancelledInto(EntityActionType cancellingAbility) {
            return true;
        }

        @Override
        public boolean refusesOwnAbilityPressedAgain() {
            return true;
        }
    }
}
