package rotp.core.mixin.client.text.tooltip;

import org.joml.Vector2ic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import rotp.core.client.ui.utils.tooltip.TooltipParams;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;

@Mixin(GuiGraphics.class)
public class GuiGraphicsMixin {

	// the vanilla positioners keep the text on the screen, not the frame around it, and the above-the-widget one can put
	// a tall tooltip past the top
	@WrapOperation(method = "renderTooltipInternal", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;positionTooltip(IIIIII)Lorg/joml/Vector2ic;"))
	private Vector2ic jojo_ripples$keepPaperOnScreen(ClientTooltipPositioner positioner, int screenWidth, int screenHeight,
			int mouseX, int mouseY, int width, int height, Operation<Vector2ic> original) {
		Vector2ic at = original.call(positioner, screenWidth, screenHeight, mouseX, mouseY, width, height);
		return TooltipParams.active() ? TooltipParams.onScreen(at.x(), at.y(), width, height, screenWidth, screenHeight) : at;
	}

	@Inject(method = "renderTooltipInternal", at = @At("RETURN"))
	public void jojo_ripples$renderTooltipPost(CallbackInfo ci) {
		TooltipParams.renderTooltipPost();
	}
}
