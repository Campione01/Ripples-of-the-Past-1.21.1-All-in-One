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
 * The R775 wheel's sectors as WheelRingArt paints them, a texel for a GUI pixel at the wheel's scale. A sector is painted and
 * uploaded again when it looks different, all of them when their number or the scale changes.
 */
final class WheelRingTexture {
	private static final ResourceLocation ART = JojoMod.resLoc("dynamic/ability_wheel_ring_art");
	@Nullable private static DynamicTexture art;
	@Nullable private static WheelRingArt.Ring painted;
	private static int[] pixels = {};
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
		boolean whole = painted == null || !ring.sameShape(painted) || scale != paintedScale;
		if (whole || !ring.equals(painted) || !Arrays.equals(timeSteps, paintedTime)) {
			if (whole) {
				pixels = WheelRingArt.paint(ring, timeSteps, scale);
				upload(art, side, new WheelRingArt.Box(0, 0, side, side));
			}
			else {
				for (int i = 0; i < ring.sectors(); i++) {
					if (!WheelRingArt.looksAlike(painted, paintedTime, ring, timeSteps, i)) {
						upload(art, side, WheelRingArt.paintSector(pixels, ring, timeSteps, scale, i));
					}
				}
			}
			painted = ring;
			paintedTime = timeSteps.clone();
			paintedScale = scale;
		}
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		BlitFloat.blit(pose, mc, ART, centreX - side / 2, centreY - side / 2, side, side, 0, BlitFloat.NO_TINT);
	}

	private static void upload(DynamicTexture texture, int side, WheelRingArt.Box box) {
		NativeImage image = texture.getPixels();
		if (image == null) {
			return;
		}
		for (int y = box.y(); y < box.y() + box.height(); y++) {
			for (int x = box.x(); x < box.x() + box.width(); x++) {
				int c = pixels[y * side + x];
				// NativeImage keeps 0xAABBGGRR
				image.setPixelRGBA(x, y, c & 0xFF00FF00 | (c & 0xFF) << 16 | c >> 16 & 0xFF);
			}
		}
		texture.bind();
		image.upload(0, box.x(), box.y(), box.x(), box.y(), box.width(), box.height(), false, false);
	}
}
