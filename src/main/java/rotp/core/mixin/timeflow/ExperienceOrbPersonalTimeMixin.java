package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;

import rotp.core.api.time.EntityTimeRates;

@Mixin(ExperienceOrb.class)
public abstract class ExperienceOrbPersonalTimeMixin {
	@Inject(method = "canMerge(Lnet/minecraft/world/entity/ExperienceOrb;II)Z", at = @At("HEAD"), cancellable = true)
	private static void jojo_ripples$keepPersonallyStoppedOrb(ExperienceOrb orb, int id, int value,
			CallbackInfoReturnable<Boolean> cir) {
		if (EntityTimeRates.isPersonallyFrozen(orb)) cir.setReturnValue(false);
	}

	@Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$denyPersonallyStoppedPickup(Player player, CallbackInfo ci) {
		if (EntityTimeRates.isPersonallyFrozen(player) || EntityTimeRates.isPersonallyFrozen((ExperienceOrb) (Object) this)) {
			ci.cancel();
		}
	}
}
