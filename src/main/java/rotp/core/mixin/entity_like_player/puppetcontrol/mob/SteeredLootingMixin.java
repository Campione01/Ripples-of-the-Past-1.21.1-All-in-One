package rotp.core.mixin.entity_like_player.puppetcontrol.mob;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;

import net.minecraft.world.entity.Mob;

/** A zombie or a piglin would trade what its guide put into its hand for whatever lies on the way. */
@Mixin(Mob.class)
public abstract class SteeredLootingMixin {

	@ModifyExpressionValue(method = "aiStep", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Mob;canPickUpLoot()Z"), require = 1)
	private boolean jojo_ripples$leaveLootToItsGuide(boolean picksUp) {
		return picksUp && SteeredMob.of((Mob) (Object) this) == null;
	}
}
