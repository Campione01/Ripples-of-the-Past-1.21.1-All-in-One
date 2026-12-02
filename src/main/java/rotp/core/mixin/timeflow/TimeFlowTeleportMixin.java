package rotp.core.mixin.timeflow;

import java.util.Set;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.RelativeMovement;
import rotp.core.api.time.TimeFlowFields;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class TimeFlowTeleportMixin {
	@Shadow public ServerPlayer player;

	@Inject(method = "teleport(DDDFFLjava/util/Set;)V", at = @At("HEAD"), require = 1)
	private void jojo_ripples$resetTimeFlowMotionSample(double x, double y, double z, float yaw, float pitch,
			Set<RelativeMovement> relative, CallbackInfo ci) {
		TimeFlowFields.resetMovementInput(player);
	}
}
