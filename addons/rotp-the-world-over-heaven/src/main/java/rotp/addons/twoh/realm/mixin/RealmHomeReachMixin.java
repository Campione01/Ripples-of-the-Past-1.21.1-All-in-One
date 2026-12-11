package rotp.addons.twoh.realm.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.realm.RealmReach;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** G6-D12: the home field's unbound range widens the core's one Stand reach, only in TWOH's own realm. */
@Mixin(value = StandEntityPunchAbility.class, remap = false)
public abstract class RealmHomeReachMixin {
    @Inject(method = "userAimReach", at = @At("RETURN"), cancellable = true)
    private static void twoh$unboundInOwnRealm(LivingEntity user, StandEntity stand, CallbackInfoReturnable<Double> info) {
        double reach = info.getReturnValueD();
        double widened = RealmReach.userAimReach(user, stand, reach);
        if (widened != reach) info.setReturnValue(widened);
    }
}
