package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.control.ClientFlightTransit;
import rotp.core.api.control.ClientFlightTransit.ViewPose;

@Mixin(Camera.class)
public abstract class CameraFlightTransitMixin {
	@Shadow protected abstract void setPosition(Vec3 position);
	@Shadow protected abstract void setRotation(float yaw, float pitch, float roll);

	@Inject(method = "setup", at = @At("RETURN"), require = 1)
	private void jojo_ripples$holdFlightView(BlockGetter level, Entity entity, boolean detached,
			boolean mirrored, float partialTick, CallbackInfo ci) {
		ViewPose held = ClientFlightTransit.heldView(entity);
		if (held != null) {
			setPosition(held.position());
			setRotation(held.yaw(), held.pitch(), held.roll());
		}
	}
}
