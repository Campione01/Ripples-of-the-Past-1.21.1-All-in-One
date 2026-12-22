package rotp.core.client.ui;

import java.util.Arrays;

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
 * The R775 wheel's sectors as WheelRingArt paints them, a texel for a GUI pixel at the wheel's scale. Painted again only when
 * what they show or the scale changes.
 */
final class WheelRingTexture {
	private static final ResourceLocation ART = JojoMod.resLoc("dynamic/ability_wheel_ring_art");
	@Nullable private static DynamicTexture art;
	@Nullable private static WheelRingArt.Ring painted;
	private static int[] paintedTime = {};
	private static float paintedScale = Float.NaN;

	private WheelRingTexture() {}

	/** The sectors round (centreX, centreY); {@code timeSteps}: WheelRingArt#timeSteps of the ring's places. */
	static void render(PoseStack pose, Minecraft mc, int centreX, int centreY, WheelRingArt.Ring ring, int[] timeSteps, float scale) {
		int side = WheelRingArt.side(ring, scale);
		NativeImage image = art != null ? art.getPixels() : null;
		if (image == null || image.getWidth() != side) {
			// registering under the same id closes the texture it replaces
			art = new DynamicTexture(side, side, true);
			mc.getTextureManager().register(ART, art);
			painted = null;
		}
		if (!ring.equals(painted) || !Arrays.equals(timeSteps, paintedTime) || scale != paintedScale) {
			upload(art, WheelRingArt.paint(ring, timeSteps, scale), side);
			painted = ring;
			paintedTime = timeSteps.clone();
			paintedScale = scale;
		}
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		BlitFloat.blit(pose, mc, ART, centreX - side / 2, centreY - side / 2, side, side, 0, BlitFloat.NO_TINT);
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
