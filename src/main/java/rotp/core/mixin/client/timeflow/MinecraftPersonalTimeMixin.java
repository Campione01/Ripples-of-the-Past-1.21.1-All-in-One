package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import rotp.core.api.time.EntityTimeRates;

@Mixin(Minecraft.class)
public abstract class MinecraftPersonalTimeMixin {
	@Shadow public LocalPlayer player;

	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$denyPersonalStopAttack(CallbackInfoReturnable<Boolean> cir) {
		if (EntityTimeRates.isPersonallyFrozen(player)) cir.setReturnValue(false);
	}

	@Inject(method = {"continueAttack", "startUseItem", "pickBlock"}, at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$denyPersonalStopInteraction(CallbackInfo ci) {
		if (EntityTimeRates.isPersonallyFrozen(player)) ci.cancel();
	}
}
