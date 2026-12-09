package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;

import rotp.core.subsystems.time.TimeFlowPlayerActions;

@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerTimeFlowFovMixin {
	// A field's clock is no sprint: the view widens with the player's own speed, as at rate 1. Only the field's share
	// comes off the speed handed on, which another mod may have changed: action-expansion takes its hand-holding out.
	@ModifyExpressionValue(method = "getFieldOfViewModifier", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/AbstractClientPlayer;getAttributeValue(Lnet/minecraft/core/Holder;)D"),
			require = 1)
	private double jojo_ripples$speedWithoutField(double speed) {
		AbstractClientPlayer player = (AbstractClientPlayer) (Object) this;
		if (TimeFlowPlayerActions.appliedMovementMultiplier(player) == 1.0F) {
			return speed;
		}
		double full = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
		return full > 0.0
				? speed * TimeFlowPlayerActions.attributeValueWithoutField(player, Attributes.MOVEMENT_SPEED) / full
				: speed;
	}
}
