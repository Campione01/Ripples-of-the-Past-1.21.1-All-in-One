package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;

import rotp.core.client.timeflow.ClientVehicleTimeFlow;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerTimeFlowVehicleMixin {
	/**
	 * A driver sends its vehicle's pose each tick. The server computes a field boat's motion itself and drops that
	 * pose, and one sent after the field let go, from a client that has not heard of it yet, would pull the boat back
	 * to where the playback was. The steering input goes out as ever.
	 */
	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;isControlledByLocalInstance()Z"), require = 1)
	private boolean jojo_ripples$fieldBoatSendsNoPose(Entity vehicle, Operation<Boolean> original) {
		return !ClientVehicleTimeFlow.isServerDriven(vehicle) && original.call(vehicle);
	}
}
