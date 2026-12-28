package rotp.addons.twentiethcenturyboy.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon;

@Mixin(Entity.class)
abstract class AnchorMixin {
    @Inject(method = "move", at = @At("HEAD"), cancellable = true)
    private void rotp20cb$anchor(MoverType type, Vec3 motion, CallbackInfo ci) {
        if (!((Object) this instanceof LivingEntity user && TwentiethCenturyBoyAddon.anchored(user))) {
            return;
        }
        // Other Stands can pull directly with SELF. Keep only the body's descent to the floor.
        if (TwentiethCenturyBoyAddon.fixedByWrite(user) || type != MoverType.SELF && type != MoverType.PLAYER
                || motion.horizontalDistanceSqr() > 0 || motion.y > 0) {
            ci.cancel();
        }
    }

    @ModifyVariable(method = "setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"), argsOnly = true)
    private Vec3 rotp20cb$resistPull(Vec3 motion) {
        if ((Object) this instanceof LivingEntity user && TwentiethCenturyBoyAddon.anchored(user)) {
            if (TwentiethCenturyBoyAddon.fixedByWrite(user)) {
                return Vec3.ZERO;
            }
            return new Vec3(0, Math.min(0, motion.y), 0);
        }
        return motion;
    }
}
