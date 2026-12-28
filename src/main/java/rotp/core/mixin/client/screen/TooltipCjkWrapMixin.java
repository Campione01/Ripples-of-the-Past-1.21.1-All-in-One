package rotp.core.mixin.client.screen;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.core.client.ui.utils.CjkTooltipWrap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

// every widget tooltip, other mods' too: only a text with CJK in it is taken, the rest returns vanilla's lines untouched
@Mixin(Tooltip.class)
public class TooltipCjkWrapMixin {

	@Inject(method = "splitTooltip", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jojo_ripples$cjkWrap(Minecraft minecraft, Component message, CallbackInfoReturnable<List<FormattedCharSequence>> cir) {
		List<FormattedCharSequence> lines = CjkTooltipWrap.lines(minecraft.font, message);
		if (lines != null) {
			cir.setReturnValue(lines);
		}
	}
}
