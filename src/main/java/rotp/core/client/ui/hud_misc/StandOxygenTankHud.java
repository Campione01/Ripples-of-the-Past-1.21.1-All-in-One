package rotp.core.client.ui.hud_misc;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandOxygenTank;
import rotp.core.powersystem.standpower.StandPower;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.tags.FluidTags;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** Draws the player's oxygen reserve right above the vanilla air bubbles (StandOxygenTankHudLayout). */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class StandOxygenTankHud {
	private static final ResourceLocation AIR = ResourceLocation.withDefaultNamespace("textures/gui/sprites/hud/air.png");
	private static final ResourceLocation AIR_BURSTING = ResourceLocation.withDefaultNamespace("textures/gui/sprites/hud/air_bursting.png");
	// by colour: the full and the bursting bubble, made from the vanilla bubbles of the resource packs in use
	private static final Map<Integer, BubbleTexture[]> TEXTURES = new HashMap<>();

	private StandOxygenTankHud() {}

	// after the vanilla layer, which a hidden air bar (a vampire's, a dying body's) cancels with it
	@SubscribeEvent
	public static void renderReserve(RenderGuiLayerEvent.Post event) {
		if (!event.getName().equals(VanillaGuiLayers.AIR_LEVEL)) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (mc.options.hideGui || player == null || mc.gameMode == null || !mc.gameMode.canHurtPlayer()) {
			return;
		}
		StandPower power = StandPower.get(player);
		StandOxygenTank tank = power != null ? power.getStandOxygenTank() : null;
		if (tank == null || !StandOxygenTankHudLayout.shows(tank.isActive(), player.isEyeInFluid(FluidTags.WATER),
				player.getAirSupply(), player.getMaxAirSupply(), tank.air(), tank.max())) {
			return;
		}
		GuiGraphics guiGraphics = event.getGuiGraphics();
		BubbleTexture[] textures = textures(mc, tank.color());
		RenderSystem.enableBlend();
		for (StandOxygenTankHudLayout.Bubble bubble : StandOxygenTankHudLayout.bubbles(guiGraphics.guiWidth(),
				guiGraphics.guiHeight(), mc.gui.rightHeight, tank.air(), tank.max())) {
			guiGraphics.blit(textures[bubble.bursting() ? 1 : 0].id(), bubble.x(), bubble.y(), 0.0F, 0.0F,
					StandOxygenTankHudLayout.SIZE, StandOxygenTankHudLayout.SIZE,
					StandOxygenTankHudLayout.SIZE, StandOxygenTankHudLayout.SIZE);
		}
		RenderSystem.disableBlend();
		mc.gui.rightHeight += StandOxygenTankHudLayout.ROW_HEIGHT;
	}

	private static BubbleTexture[] textures(Minecraft mc, int color) {
		return TEXTURES.computeIfAbsent(color & 0xFFFFFF, rgb -> new BubbleTexture[] {
				recolored(mc, AIR, rgb, "full"), recolored(mc, AIR_BURSTING, rgb, "bursting") });
	}

	private static BubbleTexture recolored(Minecraft mc, ResourceLocation source, int rgb, String name) {
		ResourceLocation id = JojoMod.resLoc("dynamic/stand_oxygen_tank/" + String.format(Locale.ROOT, "%06x_", rgb) + name);
		try (InputStream stream = mc.getResourceManager().open(source)) {
			NativeImage image = NativeImage.read(stream);
			for (int y = 0; y < image.getHeight(); y++) {
				for (int x = 0; x < image.getWidth(); x++) {
					int abgr = image.getPixelRGBA(x, y);
					int argb = abgr & 0xFF00FF00 | (abgr & 0xFF) << 16 | (abgr >> 16) & 0xFF;
					int out = StandOxygenTankHudLayout.recolor(argb, rgb);
					image.setPixelRGBA(x, y, out & 0xFF00FF00 | (out & 0xFF) << 16 | (out >> 16) & 0xFF);
				}
			}
			DynamicTexture texture = new DynamicTexture(image);
			mc.getTextureManager().register(id, texture);
			return new BubbleTexture(id, texture);
		}
		catch (Exception e) {
			JojoMod.getLogger().error("Could not make the oxygen reserve bubble {} from {}", id, source, e);
			return new BubbleTexture(source, null);
		}
	}

	private record BubbleTexture(ResourceLocation id, @Nullable DynamicTexture ownedTexture) {
		private void release(TextureManager manager) {
			if (ownedTexture != null && manager.getTexture(id, null) == ownedTexture) {
				manager.release(id);
			}
		}
	}

	public static final class ReloadListener implements ResourceManagerReloadListener {
		@Override
		public void onResourceManagerReload(ResourceManager resources) {
			TextureManager manager = Minecraft.getInstance().getTextureManager();
			for (BubbleTexture[] textures : TEXTURES.values()) {
				for (BubbleTexture texture : textures) {
					texture.release(manager);
				}
			}
			TEXTURES.clear();
		}
	}
}
