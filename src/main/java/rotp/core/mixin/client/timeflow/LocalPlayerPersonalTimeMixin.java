package rotp.core.mixin.client.timeflow;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.client.player.LocalPlayer;

import rotp.core.api.time.EntityTimeRates;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerPersonalTimeMixin {
	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/AbstractClientPlayer;tick()V"))
	private void jojo_ripples$holdLocalBodyInPersonalStop(LocalPlayer player, Operation<Void> original) {
		if (!EntityTimeRates.isPersonallyFrozen(player)) original.call(player);
	}
}
