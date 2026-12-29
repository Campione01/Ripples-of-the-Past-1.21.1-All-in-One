package rotp.addons.lonesomeme.mixin;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.lonesomeme.arm.RopeArmEntity;

@Mixin(Camera.class)
abstract class RopeArmCameraMixin {
    @Shadow protected abstract void setPosition(Vec3 position);
    @Shadow public abstract Vec3 getPosition();

    // Before the third person view moves off from the eye.
    @Inject(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setPosition(DDD)V", shift = At.Shift.AFTER))
    private void rotp_lonesomeme$followTheRope(BlockGetter level, Entity entity, boolean detached, boolean reverse,
            float partialTick, CallbackInfo ci) {
        if (entity instanceof RopeArmEntity arm) setPosition(arm.getDrawnEye(getPosition(), partialTick));
    }
}
