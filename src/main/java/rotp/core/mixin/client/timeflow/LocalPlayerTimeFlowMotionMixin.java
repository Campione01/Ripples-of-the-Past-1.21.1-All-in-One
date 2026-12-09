package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidType;

import rotp.core.subsystems.time.TimeFlowPlayerActions;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerTimeFlowMotionMixin {
	// The climb or descent of creative flight: Player.travel adds it in each vanilla tick of a field tick.
	@WrapOperation(method = "aiStep", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"),
			require = 1)
	private void jojo_ripples$flightLiftAtRate(LocalPlayer player, Vec3 motion, Operation<Void> original) {
		if (!TimeFlowPlayerActions.liftFlight(player, motion.y - player.getDeltaMovement().y)) {
			original.call(player, motion);
		}
	}

	// Sneaking down a fluid, as the kick up it is scaled.
	@WrapOperation(method = "aiStep", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;sinkInFluid(Lnet/neoforged/neoforge/fluids/FluidType;)V"),
			require = 1)
	private void jojo_ripples$sinkAtRate(LocalPlayer player, FluidType fluid, Operation<Void> original) {
		TimeFlowPlayerActions.sinkInFluid(player, fluid, () -> original.call(player, fluid));
	}
}
