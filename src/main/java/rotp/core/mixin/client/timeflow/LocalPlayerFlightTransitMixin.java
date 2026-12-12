package rotp.core.mixin.client.timeflow;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.control.ClientFlightTransit;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerFlightTransitMixin {
	@WrapOperation(method = "sendPosition", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;isControlledCamera()Z"), require = 1)
	private boolean jojo_ripples$sendFlightPosition(LocalPlayer player, Operation<Boolean> original) {
		return original.call(player) && !ClientFlightTransit.sendFlightPosition(player);
	}

	@ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 1)
	private Vec3 jojo_ripples$limitFlightMotion(Vec3 motion) {
		return ClientFlightTransit.limitMotion((LocalPlayer) (Object) this, motion);
	}
}
