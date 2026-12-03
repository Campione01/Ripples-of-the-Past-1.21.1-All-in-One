package rotp.core.mixin.client.gui;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationSectionScreen;
import rotp.core.config.client.screen.ConfigResetGuard;

// NeoForge's settings page resets the page at the press of Reset (Undo brings it back until Done); on a ROTP mod's page it asks first
@Mixin(value = ConfigurationSectionScreen.class, remap = false)
public abstract class ConfigSectionResetConfirmMixin {
	@Inject(method = "createResetButton", at = @At("TAIL"), remap = false)
	private void rotp$confirmReset(CallbackInfo ci) {
		ConfigResetGuard.guard((ConfigurationSectionScreen) (Object) this);
	}
}
