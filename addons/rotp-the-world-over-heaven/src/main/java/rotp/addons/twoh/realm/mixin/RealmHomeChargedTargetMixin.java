package rotp.addons.twoh.realm.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.realm.RealmHomeField;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchChargedAbility;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

/** G6-D12: the charged heavy punch's counterpart of RealmHomeTargetMixin (its pick is getPerformTarget). */
@Mixin(value = StandEntityHeavyPunchChargedAbility.StandEntityChargedHeavy.class, remap = false)
public abstract class RealmHomeChargedTargetMixin {
    @Inject(method = "getPerformTarget", at = @At("RETURN"), cancellable = true)
    private void twoh$steppedTarget(StandEntity stand, CallbackInfoReturnable<ActionTarget> info) {
        ActionTarget picked = info.getReturnValue();
        ActionTarget held = RealmHomeField.heldTarget(stand, (EntityActionInstance) (Object) this, picked);
        if (held != picked) info.setReturnValue(held);
    }
}
