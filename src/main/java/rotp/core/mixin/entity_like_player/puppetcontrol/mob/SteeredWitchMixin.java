package rotp.core.mixin.entity_like_player.puppetcontrol.mob;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;

import net.minecraft.world.entity.monster.Witch;

/** A witch drinks outside her AI, and with it empties her main hand. */
@Mixin(Witch.class)
public abstract class SteeredWitchMixin {

	@ModifyExpressionValue(method = "aiStep", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/monster/Witch;isAlive()Z"), require = 1)
	private boolean jojo_ripples$drinkOnlyByHerself(boolean alive) {
		return alive && SteeredMob.of((Witch) (Object) this) == null;
	}
}
