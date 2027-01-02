package rotp.addons.oasis.ability;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The wearer's own fist. With half of him in soft ground an elbow drives it, which the controller answers for. */
public final class OasisPunchAbility extends StandEntityPunchAbility {
    public OasisPunchAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, Punch::new);
        punchImpactSound(OasisAddon.PUNCH);
        // a worn suit has no arms that come without it: no arms' mode
        standArmsForm(AutoSummonMode.DISABLED);
    }

    private static final class Punch extends StandEntityPunch {
        Punch(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void onActionSet(EntityActionInstance prevAction) {
            super.onActionSet(prevAction);
            LivingEntity wearer = getPowerUser();
            if (!level().isClientSide() && !isRestoringInputLifecycle() && wearer != null) {
                wearer.swing(InteractionHand.MAIN_HAND, true);
            }
        }

        @Override
        public void actionPerformStart() {
            super.actionPerformStart();
            if (getPerformer() instanceof OasisControllerEntity stand) {
                stand.soundElbow();
            }
        }

        @Override
        protected boolean shouldPlayStandCrySound(Level level, StandEntity stand) {
            return false;
        }
    }
}
