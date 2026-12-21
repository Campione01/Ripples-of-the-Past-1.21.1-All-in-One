package rotp.core.client.ui;

import javax.annotation.Nullable;

import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.core.JojoMod;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * The R775 ring as WheelRingArt paints it, texel for GUI pixel at the wheel's scale, in two textures: the ring and the arc,
 * then the hovered body's glow, drawn in the glow's tint. Painted again only when what the ring shows or its scale changes.
 */
final class WheelRingTexture {
	private static final ResourceLocation ART = JojoMod.resLoc("dynamic/ability_wheel_ring_art");
	private static final ResourceLocation GLOW = JojoMod.resLoc("dynamic/ability_wheel_ring_glow");
	@Nullable private static DynamicTexture art;
	@Nullable private static DynamicTexture glow;
	@Nullable private static WheelRingArt.Ring painted;
	private static float paintedScale = Float.NaN;

	private WheelRingTexture() {}

	/** The ring centred on (centreX, centreY); {@code glowTint} 0 for no glow. */
	static void render(PoseStack pose, Minecraft mc, int centreX, int centreY, WheelRingArt.Ring ring, float scale, int glowTint) {
		int side = WheelRingArt.size(scale);
		NativeImage image = art != null ? art.getPixels() : null;
		if (image == null || image.getWidth() != side || glow == null) {
			art = register(mc, ART, side);
			glow = register(mc, GLOW, side);
			painted = null;
		}
		if (!ring.equals(painted) || scale != paintedScale) {
			int[][] layers = WheelRingArt.paint(ring, scale);
			upload(art, layers[0], side);
			upload(glow, layers[1], side);
			painted = ring;
			paintedScale = scale;
		}
		int x = centreX - side / 2;
		int y = centreY - side / 2;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		BlitFloat.blit(pose, mc, ART, x, y, side, side, 0, BlitFloat.NO_TINT);
		if ((ring.hovered() >= 0 || ring.arcHovered() >= 0) && glowTint >>> 24 != 0) {
			BlitFloat.blit(pose, mc, GLOW, x, y, side, side, 0, glowTint);
		}
	}

	// registering under the same id closes the texture it replaces
	private static DynamicTexture register(Minecraft mc, ResourceLocation id, int side) {
		DynamicTexture texture = new DynamicTexture(side, side, true);
		mc.getTextureManager().register(id, texture);
		return texture;
	}

	private static void upload(DynamicTexture texture, int[] argb, int side) {
		NativeImage image = texture.getPixels();
		if (image == null) {
			return;
		}
		for (int y = 0; y < side; y++) {
			for (int x = 0; x < side; x++) {
				int c = argb[y * side + x];
				// NativeImage keeps 0xAABBGGRR
				image.setPixelRGBA(x, y, c & 0xFF00FF00 | (c & 0xFF) << 16 | c >> 16 & 0xFF);
			}
		}
		texture.upload();
	}
}
