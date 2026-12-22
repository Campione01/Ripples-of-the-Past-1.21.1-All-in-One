package rotp.core.mixin.playersteering.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.subsystems.playersteering.client.HeldPlayerClient;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;

@Mixin(MultiPlayerGameMode.class)
public abstract class HeldPlayerItemUseMixin {
	/** The client lets go of an item in use whenever its own use key is up: a bow somebody else draws would never be drawn. */
	@Inject(method = "releaseUsingItem", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$leaveTheItemToTheMind(CallbackInfo ci) {
		if (HeldPlayerClient.handsAreTaken()) {
			ci.cancel();
		}
	}
}
