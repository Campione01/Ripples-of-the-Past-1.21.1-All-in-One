package rotp.addons.twoh.realm.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.realm.RealmHomeField;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

/**
 * G6-D12: a punch, heavy punch or barrage that the home field stepped to its target strikes that target when the core's
 * own pick (made from the user's side) finds nothing; the server chose it with its own ray as the attack started.
 */
@Mixin(value = {StandEntityPunchAbility.StandEntityPunch.class, StandEntityHeavyPunchAbility.StandEntityHeavyPunch.class,
        StandEntityBarrageAbility.StandEntityBarrage.class}, remap = false)
public abstract class RealmHomeTargetMixin {
    @Inject(method = "getPunchTarget", at = @At("RETURN"), cancellable = true)
    private void twoh$steppedTarget(StandEntity stand, CallbackInfoReturnable<ActionTarget> info) {
        ActionTarget picked = info.getReturnValue();
        ActionTarget held = RealmHomeField.heldTarget(stand, (EntityActionInstance) (Object) this, picked);
        if (held != picked) info.setReturnValue(held);
    }
}
