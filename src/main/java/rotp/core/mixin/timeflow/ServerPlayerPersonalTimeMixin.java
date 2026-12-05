package rotp.core.mixin.timeflow;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.subsystems.time.PersonalTime;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerPersonalTimeMixin implements PersonalTime.RespawnProtection {
	@Shadow private int spawnInvulnerableTime;

	@WrapOperation(method = "doTick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Player;tick()V"))
	private void jojo_ripples$holdPlayerBodyInPersonalStop(ServerPlayer player, Operation<Void> original) {
		if (!EntityTimeRates.isPersonallyFrozen(player)) original.call(player);
	}

	@Override
	public void jojo_ripples$tickSpawnProtection() {
		if (spawnInvulnerableTime > 0) spawnInvulnerableTime--;
	}
}
