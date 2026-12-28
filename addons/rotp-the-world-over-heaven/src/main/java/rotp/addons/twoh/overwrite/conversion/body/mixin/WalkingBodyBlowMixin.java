package rotp.addons.twoh.overwrite.conversion.body.mixin;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.addons.twoh.overwrite.conversion.body.BodyNature;
import rotp.addons.twoh.overwrite.conversion.body.Walkers;
import rotp.addons.twoh.overwrite.conversion.body.WalkingBody;
import rotp.core.api.entity.TargetContacts;
import rotp.core.powersystem.standpower.entity.StandEntity;

@Mixin(value = StandEntity.class, remap = false)
abstract class WalkingBodyBlowMixin {
    @Inject(method = "hurtWithStandAttack", at = @At("HEAD"), cancellable = true)
    private void twoh$hitWalkingBlock(Entity contact, DamageSource source, float amount, CallbackInfoReturnable<Boolean> result) {
        WalkingBody body = Walkers.bodyOf(TargetContacts.owner(contact));
        if (body != null) result.setReturnValue(BodyNature.isBrokenBy((StandEntity) (Object) this, body, source));
    }
}
