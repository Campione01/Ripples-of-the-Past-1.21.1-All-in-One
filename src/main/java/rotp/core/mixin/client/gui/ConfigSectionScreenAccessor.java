package rotp.core.mixin.client.gui;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.gui.components.Button;
import net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationSectionScreen;

/** The two fields of NeoForge's settings page that the Reset confirmation needs: its Reset button and which mod it is for. */
@Mixin(value = ConfigurationSectionScreen.class, remap = false)
public interface ConfigSectionScreenAccessor {
	@Accessor(value = "resetButton", remap = false)
	Button rotp$resetButton();

	@Accessor(value = "resetButton", remap = false)
	void rotp$setResetButton(Button button);

	@Accessor(value = "context", remap = false)
	ConfigurationSectionScreen.Context rotp$context();
}
