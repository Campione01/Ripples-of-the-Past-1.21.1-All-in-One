package rotp.addons.twoh.overwrite.race.mixin;

import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.race.RaceVanillaWeaknesses;
import rotp.core.api.entity.EntityWeaknesses;

@Mixin(Mob.class)
abstract class MobDaylightWeaknessMixin {
    @Inject(method = "isSunBurnTick", at = @At("HEAD"), cancellable = true)
    private void twoh$skipDaylightBurn(CallbackInfoReturnable<Boolean> callback) {
        Mob target = (Mob) (Object) this;
        if (!target.level().isClientSide() && RaceVanillaWeaknesses.FULL.equals(
                EntityWeaknesses.activeGrade(target, RaceVanillaWeaknesses.DAYLIGHT_FIRE))) {
            callback.setReturnValue(false);
        }
    }
}
