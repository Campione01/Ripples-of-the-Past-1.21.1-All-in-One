package rotp.core.mixin.timeflow;

import com.llamalad7.mixinextras.sugar.Local;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.Boat;
import rotp.core.subsystems.time.TimeFlowVehicles;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerVehicleTimeFlowMixin {
	@Shadow private boolean clientVehicleIsFloating;

	// The native handler has checked the packet and confirmed this player controls the tracked root vehicle.
	// This point also follows the time-stop vehicle guard at the first getX call.
	@Inject(method = "handleMoveVehicle", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;getDeltaMovement()Lnet/minecraft/world/phys/Vec3;"),
			cancellable = true, require = 1)
	private void jojo_ripples$keepServerBoatPosition(ServerboundMoveVehiclePacket packet, CallbackInfo ci,
			@Local Entity vehicle) {
		if (vehicle instanceof Boat && !Float.isNaN(TimeFlowVehicles.motionRate(vehicle))) {
			// Boat.tick sends the authoritative pose once. Its client echo needs no reply.
			clientVehicleIsFloating = false;
			ci.cancel();
		}
	}
}
