package rotp.addons.twoh.overwrite.orders.mixin;

import javax.annotation.Nullable;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.MobOrders;

@Mixin(TargetingConditions.class)
abstract class TargetingConditionsOrderMixin {
    @Shadow @Final private boolean isCombat;

    // The dragon's phases and the Wither's side heads ask here and never set a target.
    @Inject(method = "test", at = @At("HEAD"), cancellable = true)
    private void twoh$calmPicksNobody(@Nullable LivingEntity attacker, LivingEntity target,
            CallbackInfoReturnable<Boolean> cir) {
        if (isCombat && MobOrders.calm(attacker)) cir.setReturnValue(false);
    }
}
