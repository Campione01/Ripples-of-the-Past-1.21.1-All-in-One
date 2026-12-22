package rotp.core.mixin.entity_like_player.puppetcontrol.mob;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;

/** A villager, a piglin or a goat thinks with its brain in the same step that lets its body go on (SteeredMob). */
@Mixin(Brain.class)
public abstract class BrainSilenceMixin {

	@Inject(method = "tick", at = @At("HEAD"), cancellable = true, require = 1)
	private void jojo_ripples$silenceWhileSteered(ServerLevel level, LivingEntity owner, CallbackInfo ci) {
		if (SteeredMob.silencesBrain(owner)) {
			ci.cancel();
		}
	}
}
