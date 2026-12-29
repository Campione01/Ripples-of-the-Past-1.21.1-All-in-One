package rotp.addons.d4c.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.d4c.D4CCorpseTravel;

@Mixin(Entity.class)
abstract class CorpseStuckBlockMixin {
    @Shadow protected Vec3 stuckSpeedMultiplier;

    // makeStuckInBlock resets fall distance on contact. Its drag applies on the next move.
    @Inject(method = "move", at = @At("HEAD"))
    private void d4c$ignoreBlockDrag(MoverType type, Vec3 movement, CallbackInfo ci) {
        if (stuckSpeedMultiplier != Vec3.ZERO && D4CCorpseTravel.ignoresBlockDrag((Entity) (Object) this)) {
            stuckSpeedMultiplier = Vec3.ZERO;
        }
    }

    @Inject(method = {"addPassenger", "removePassenger"}, at = @At("RETURN"))
    private void d4c$refreshRiddenSpeed(Entity passenger, CallbackInfo ci) {
        D4CCorpseTravel.passengersChanged((Entity) (Object) this);
    }
}
