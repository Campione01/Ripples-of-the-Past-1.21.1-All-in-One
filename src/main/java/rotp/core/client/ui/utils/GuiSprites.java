package rotp.core.client.ui.utils;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;

/** Sprites of the GUI atlas with a tint and at fractions of a pixel, whole or a part, which GuiGraphics#blitSprite has not. */
public final class GuiSprites {
	private GuiSprites() {}

	/** The whole sprite over {@code width} x {@code height} GUI units; {@code tint}: ARGB, multiplied into it. */
	public static void draw(PoseStack pose, ResourceLocation sprite, float x, float y, float width, float height, int tint) {
		TextureAtlasSprite found = Minecraft.getInstance().getGuiSprites().getSprite(sprite);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		BlitFloat.blit(pose, Minecraft.getInstance(), found, x, y, width, height, 0, tint);
	}

	/**
	 * The part at ({@code u}, {@code v}) of a sprite that is {@code spriteWidth} x {@code spriteHeight}, unscaled. A resource
	 * pack's sprite of another resolution is cut at the same shares.
	 */
	public static void drawPart(PoseStack pose, ResourceLocation sprite, int spriteWidth, int spriteHeight, int u, int v,
			float x, float y, int width, int height, int tint) {
		if (width <= 0 || height <= 0) {
			return;
		}
		TextureAtlasSprite found = Minecraft.getInstance().getGuiSprites().getSprite(sprite);
		float u0 = found.getU(u / (float) spriteWidth);
		float v0 = found.getV(v / (float) spriteHeight);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		BlitFloat.blit(pose, Minecraft.getInstance(), found.atlasLocation(), x, y, width, height, 0, u0, v0,
				found.getU((u + width) / (float) spriteWidth) - u0, found.getV((v + height) / (float) spriteHeight) - v0, 1, 1, tint);
	}
}
