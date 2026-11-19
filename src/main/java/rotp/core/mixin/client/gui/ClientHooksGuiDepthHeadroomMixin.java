package rotp.core.mixin.client.gui;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.ClientHooks;
import rotp.core.client.ui.GuiDepthHeadroom;
import rotp.core.core.JojoMod;

// GameRenderer.render takes both the GUI projection's far plane and the model-view z (10000 - far) from this value, so
// raising it gives every GUI layer more depth room without moving anything already drawn (see GuiDepthHeadroom).
@Mixin(value = ClientHooks.class, remap = false)
public abstract class ClientHooksGuiDepthHeadroomMixin {
	@Unique
	private static boolean jojo_ripples$headroomLogged;

	@ModifyReturnValue(method = "getGuiFarPlane", at = @At("RETURN"), remap = false)
	private static float jojo_ripples$guiDepthHeadroom(float farPlane) {
		float extended = GuiDepthHeadroom.farPlane(farPlane);
		if (!jojo_ripples$headroomLogged) {
			Minecraft minecraft = Minecraft.getInstance();
			// the HUD layer count enters NeoForge's value only in a level; before that it may not be complete yet
			if (minecraft.level != null) {
				jojo_ripples$headroomLogged = true;
				int layers = minecraft.gui.getLayerCount();
				JojoMod.getLogger().info(
						"GUI depth headroom applied: far plane {} -> {} with {} HUD layers; the top layer keeps {} above its base",
						farPlane, extended, layers, GuiDepthHeadroom.roomAboveLayer(extended, layers - 1));
			}
		}
		return extended;
	}
}
