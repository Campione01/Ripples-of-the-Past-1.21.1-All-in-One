package rotp.core.mixin.entity_like_player.puppetcontrol.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.core.subsystems.entity_puppetcontrol.client.mob.ClientMobController;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.client.gui.Gui;

/** While a creature is steered the attack indicator at the crosshair is about its blows and shots, not about the player's. */
@Mixin(Gui.class)
public abstract class GuiSteeredMobRestMixin {

	@ModifyExpressionValue(method = "renderCrosshair", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;getAttackStrengthScale(F)F"))
	private float jojo_ripples$showItsRest(float playersOwn) {
		return ClientMobController.readyShare(playersOwn);
	}

	@ModifyExpressionValue(method = "renderCrosshair", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;getCurrentItemAttackStrengthDelay()F"))
	private float jojo_ripples$showItIsReady(float playersOwnTicks) {
		return ClientMobController.attackDelayTicks(playersOwnTicks);
	}
}
