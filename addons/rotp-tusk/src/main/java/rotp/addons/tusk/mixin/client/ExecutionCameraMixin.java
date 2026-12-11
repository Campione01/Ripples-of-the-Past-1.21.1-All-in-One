package rotp.addons.tusk.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.tusk.client.execution.MountedExecutionClient;

/**
 * 0.8.0 MountedExecutionClient.camera: the executioner's view rises and falls back with his body, stopped short of
 * blocks. The eye is moved later in Camera.setup than the core's own eye adjustments (its directional-gravity eye at
 * setPosition), whatever order the mixins apply in: in a detached view just before the zoom distance is asked, so
 * vanilla getMaxZoom measures from the moved eye; in an attached view where the sleeping check comes.
 */
@Mixin(Camera.class)
public abstract class ExecutionCameraMixin {
    @Shadow
    protected abstract void setPosition(Vec3 position);

    @Shadow
    public abstract Vec3 getPosition();

    @Inject(method = "setup", at = @At(value = "INVOKE",
            target = "Lnet/neoforged/neoforge/client/ClientHooks;getDetachedCameraDistance(Lnet/minecraft/client/Camera;ZFF)F"))
    private void rotp_t$detachedLift(BlockGetter level, Entity entity, boolean detached, boolean reverse,
            float partial, CallbackInfo ci) {
        lift(level, entity, partial);
    }

    @Inject(method = "setup", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;isSleeping()Z"))
    private void rotp_t$attachedLift(BlockGetter level, Entity entity, boolean detached, boolean reverse,
            float partial, CallbackInfo ci) {
        lift(level, entity, partial);
    }

    private void lift(BlockGetter level, Entity entity, float partial) {
        Vec3 eye = MountedExecutionClient.liftedEye(level, entity, getPosition(), partial);
        if (eye != null) {
            setPosition(eye);
        }
    }
}
