package rotp.addons.oasis.ability;

import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;

/** Both of the wearer's fists. */
public final class OasisBarrageAbility extends StandEntityBarrageAbility {
    private static final int ELBOW_SOUND_EVERY_TICKS = 4;

    public OasisBarrageAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, Barrage::new);
        barrageHitSound(OasisAddon.PUNCH);
        barrageCrySound(OasisAddon.BARRAGE);
        // A barrage that puts the suit on counts as one of bare arms.
        barrageCryInArmsOnly();
        // as OasisPunchAbility
        standArmsForm(AutoSummonMode.DISABLED);
    }

    private static final class Barrage extends StandEntityBarrage {
        Barrage(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionTick() {
            super.actionTick();
            if (level().isClientSide() || getPhase() != ActionPhase.PERFORM || !(getPerformer() instanceof OasisControllerEntity stand)) {
                return;
            }
            // On top of what the core takes. When it cannot be paid, the core's own share ends the barrage in the next tick.
            StandPower power = StandPower.get(getPowerUser());
            if (power != null) {
                power.consumeStamina(OasisSpec.BARRAGE_EXTRA_STAMINA_PER_TICK, true);
            }
            if (hitsThisTick > 0 && stand.tickCount % ELBOW_SOUND_EVERY_TICKS == 0) {
                stand.soundElbow();
            }
        }
    }
}
