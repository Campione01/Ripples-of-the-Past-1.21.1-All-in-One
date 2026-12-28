package rotp.addons.mandom.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.addons.mandom.client.rewind.MandomRetraceCamera;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;

/**
 * The view of Mandom's user retracing his own path after a rewind (MandomRetraceCamera): placed last in
 * Camera.setup, after every other adjustment, so for those frames the retrace owns the view. Third person keeps the
 * zoom distance vanilla asked for and clips it from the retraced eye.
 */
@Mixin(Camera.class)
public abstract class MandomRetraceCameraMixin {
    @Unique
    private float rotp_mandom$detachedZoom = 4.0F;

    @Shadow
    protected abstract void setRotation(float yRot, float xRot, float roll);

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Shadow
    protected abstract void move(float zoom, float dy, float dx);

    @Shadow
    private float getMaxZoom(float maxZoom) {
        throw new AssertionError();
    }

    @Shadow
    public abstract float getRoll();

    @ModifyArg(method = "setup", require = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;getMaxZoom(F)F"))
    private float rotp_mandom$keepZoom(float zoom) {
        rotp_mandom$detachedZoom = zoom;
        return zoom;
    }

    @Inject(method = "setup", require = 1, at = @At("TAIL"))
    private void rotp_mandom$retrace(BlockGetter level, Entity entity, boolean detached, boolean thirdPersonReverse,
            float partialTick, CallbackInfo ci) {
        if (!MandomRetraceCamera.pose(entity, partialTick)) {
            return;
        }
        float yaw = MandomRetraceCamera.yaw();
        float pitch = MandomRetraceCamera.pitch();
        if (detached && thirdPersonReverse) {
            yaw += 180.0F;
            pitch = -pitch;
        }
        setRotation(yaw, pitch, getRoll());
        setPosition(MandomRetraceCamera.x(), MandomRetraceCamera.y(), MandomRetraceCamera.z());
        if (detached) {
            move(-getMaxZoom(rotp_mandom$detachedZoom), 0.0F, 0.0F);
        }
    }
}
