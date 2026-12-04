package rotp.core.mixin.client.gui;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationListScreen;
import net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationSectionScreen;
import rotp.core.config.client.screen.ConfigResetGuard;

// a list page makes its own Reset button, and does not use the section page's
@Mixin(value = ConfigurationListScreen.class, remap = false)
public abstract class ConfigListResetConfirmMixin {
	@Inject(method = "createResetButton", at = @At("TAIL"), remap = false)
	private void rotp$confirmReset(CallbackInfo ci) {
		ConfigResetGuard.guard((ConfigurationSectionScreen) (Object) this);
	}
}
