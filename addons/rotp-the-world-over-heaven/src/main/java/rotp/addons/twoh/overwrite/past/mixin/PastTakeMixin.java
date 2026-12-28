package rotp.addons.twoh.overwrite.past.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.overwrite.past.PastThings;

/** The one call that every creature makes when it takes an item from the ground. */
@Mixin(LivingEntity.class)
abstract class PastTakeMixin {
    @Inject(method = "take", at = @At("HEAD"))
    private void twoh$noteWhatIsTaken(Entity thing, int amount, CallbackInfo ci) {
        PastThings.takes((LivingEntity) (Object) this, thing, amount);
    }
}
