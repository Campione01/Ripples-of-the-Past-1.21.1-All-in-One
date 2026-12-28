package rotp.addons.anubis.strike;

import javax.annotation.Nullable;

import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Whether a Stand is in the middle of a barrage of its own. Server only. */
public final class StandBarrage {
    private StandBarrage() {}

    /** @param stand null for whoever has none out: they have no barrage either */
    public static boolean runs(@Nullable StandEntity stand) {
        EntityActionInstance action = stand == null ? null : LivingComponentAction.getCurEntityAction(stand);
        return action != null && !action.isOver() && action.getPhase() == ActionPhase.PERFORM
                && action.ability instanceof StandEntityBarrageAbility;
    }
}
