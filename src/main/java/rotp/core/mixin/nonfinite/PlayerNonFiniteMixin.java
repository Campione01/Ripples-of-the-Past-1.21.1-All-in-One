package rotp.core.mixin.nonfinite;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import rotp.core.mechanics.NonFiniteGuard;

import net.minecraft.world.entity.player.Player;

/** A player keeps his absorption in synched data, written by his own override. */
@Mixin(Player.class)
public abstract class PlayerNonFiniteMixin {
	@ModifyVariable(method = "internalSetAbsorptionAmount", at = @At("HEAD"), argsOnly = true)
	private float jojo_ripples$refuseNonFiniteAbsorption(float amount) {
		if (!NonFiniteGuard.refuses("absorption", amount)) {
			return amount;
		}
		float current = ((Player) (Object) this).getAbsorptionAmount();
		return Float.isFinite(current) ? current : 0.0F;
	}
}
