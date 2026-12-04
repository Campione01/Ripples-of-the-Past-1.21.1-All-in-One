package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import rotp.core.subsystems.time.TimeFlowCatchUp;

/** The time a server sends a level every second waits while it catches up after a stall: see TimeFlowCatchUp. */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerTimeFlowCatchUpMixin implements TimeFlowCatchUp.TimeSync {
	@Shadow
	private void synchronizeTime(ServerLevel level) {
		throw new AssertionError();
	}

	@Override
	public void jojo_ripples$synchronizeTime(ServerLevel level) {
		synchronizeTime(level);
	}

	@WrapOperation(method = "tickChildren", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/MinecraftServer;synchronizeTime(Lnet/minecraft/server/level/ServerLevel;)V"),
			require = 1)
	private void jojo_ripples$holdTimeWhileCatchingUp(MinecraftServer server, ServerLevel level, Operation<Void> original) {
		if (TimeFlowCatchUp.sendsPeriodicTime(server, level)) {
			original.call(server, level);
		}
	}
}
