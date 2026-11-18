package rotp.core.mixin.client.phantom;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import rotp.core.client.phantom.PhantomContext;

/** What the phantoms of a moment would sound like is never heard. */
@Mixin(SoundManager.class)
public abstract class SoundManagerPhantomMixin {
	@Inject(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$phantomSound(SoundInstance sound, CallbackInfo ci) {
		if (PhantomContext.active) {
			ci.cancel();
		}
	}

	@Inject(method = "playDelayed(Lnet/minecraft/client/resources/sounds/SoundInstance;I)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$phantomSoundDelayed(SoundInstance sound, int delay, CallbackInfo ci) {
		if (PhantomContext.active) {
			ci.cancel();
		}
	}

	// The hum of a minecart or a bee that a packet of a clip makes.
	@Inject(method = "queueTickingSound(Lnet/minecraft/client/resources/sounds/TickableSoundInstance;)V", at = @At("HEAD"),
			cancellable = true)
	private void jojo_ripples$phantomSoundQueued(TickableSoundInstance sound, CallbackInfo ci) {
		if (PhantomContext.active) {
			ci.cancel();
		}
	}
}
