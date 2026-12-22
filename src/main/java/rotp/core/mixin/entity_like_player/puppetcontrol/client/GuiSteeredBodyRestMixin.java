package rotp.core.mixin.entity_like_player.puppetcontrol.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import rotp.core.subsystems.entity_puppetcontrol.client.ClientEntityController;
import rotp.core.subsystems.entity_puppetcontrol.client.RestSign;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.client.gui.Gui;

/** While a body is steered the attack indicator at the crosshair is about its blows and shots, not about the player's. */
@Mixin(Gui.class)
public abstract class GuiSteeredBodyRestMixin {

	@ModifyExpressionValue(method = "renderCrosshair", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;getAttackStrengthScale(F)F"))
	private float jojo_ripples$showItsRest(float playersOwn) {
		RestSign sign = jojo_ripples$sign();
		return sign != null ? sign.readyShare() : playersOwn;
	}

	@ModifyExpressionValue(method = "renderCrosshair", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;getCurrentItemAttackStrengthDelay()F"))
	private float jojo_ripples$showItIsReady(float playersOwnTicks) {
		return jojo_ripples$sign() != null ? RestSign.SLOW_BLOW_TICKS : playersOwnTicks;
	}

	@Unique
	private static RestSign jojo_ripples$sign() {
		ClientEntityController controller = ClientEntityController.getInstance();
		return controller != null ? controller.restSign() : null;
	}
}
