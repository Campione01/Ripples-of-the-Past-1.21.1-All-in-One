package rotp.core.mixin.client.gui;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationSectionScreen;
import rotp.core.config.client.screen.ConfigResetGuard;

// a setting without a tooltip shows the English comment of its config file on NeoForge's settings page; on a ROTP mod's page it shows its name alone
@Mixin(value = ConfigurationSectionScreen.class, remap = false)
public abstract class ConfigSectionCommentMixin {
	@Inject(method = "getComment", at = @At("HEAD"), cancellable = true, remap = false)
	private void rotp$noFileComment(String key, CallbackInfoReturnable<String> cir) {
		if (ConfigResetGuard.isRotp(((ConfigSectionScreenAccessor) this).rotp$context().modId())) {
			cir.setReturnValue(null);
		}
	}
}
