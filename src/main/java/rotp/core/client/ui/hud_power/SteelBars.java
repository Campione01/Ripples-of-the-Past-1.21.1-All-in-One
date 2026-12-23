package rotp.core.client.ui.hud_power;

import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.core.JojoMod;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/**
 * The thin 152 x 5 bar of the R775 look, for the stamina still filling up with the Stand away. Its housing goes through
 * {@link Bars#_renderHorizontalBar}, which add-ons hook. The big bars are {@link AbilityBars}.
 */
public final class SteelBars {
	public static final int LENGTH_MINI = 152;
	public static final int WIDTH_MINI = 5;

	public static final ResourceLocation MINI_HOUSING = texture("bar_horizontal_mini_empty.png");
	/** The mini bar's notches: v 0..4 over the fill, v 5..9 over the bed. */
	public static final ResourceLocation MINI_NOTCHES = texture("bar_horizontal_mini_scale.png");
	/** The stamina mini bar's fill (v 0..4) and its lit edge for each column (v 5..9). */
	public static final ResourceLocation MINI_STAMINA = texture("bar_horizontal_mini_stamina.png");

	private SteelBars() {}

	private static ResourceLocation texture(String name) {
		return JojoMod.resLoc("textures/hud/v1/bars/" + name);
	}

	/** The fill's end column: the bar's {@code inset}-pixel ends hold no fill. */
	public static int fillEnd(float length, int inset, float fill) {
		float safeFill = Math.max(0.0F, Math.min(1.0F, fill));
		return inset + Math.round((length - 2 * inset) * safeFill);
	}

	/**
	 * The 152 px mini bar in its power's tones: the housing (through {@link Bars#_renderHorizontalBar}), the fill
	 * ({@code atlas} 152 x 10: v 0..4 the fill, v 5..9 its lit edge for each column) and the notches.
	 */
	public static void renderStyledMini(PoseStack poseStack, float x, float y, float fill, ResourceLocation atlas) {
		Minecraft mc = Minecraft.getInstance();
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		Bars._renderHorizontalBar(poseStack, x, y, 0, LENGTH_MINI, WIDTH_MINI, MINI_HOUSING, null, null, BlitFloat.NO_TINT, 1);
		int end = fillEnd(LENGTH_MINI, 1, fill);
		if (end > 1) {
			BlitFloat.blit(poseStack, mc, atlas, x + 1, y + 1, end - 1, 3, 0,
					1, 1, end - 1, 3, LENGTH_MINI, 2 * WIDTH_MINI, BlitFloat.NO_TINT);
			if (end < LENGTH_MINI - 1) {
				BlitFloat.blit(poseStack, mc, atlas, x + end - 1, y + 1, 1, 3, 0,
						end - 1, WIDTH_MINI + 1, 1, 3, LENGTH_MINI, 2 * WIDTH_MINI, BlitFloat.NO_TINT);
			}
		}
		// v 0..4 of the notches over the fill, v 5..9 over the bed
		BlitFloat.blit(poseStack, mc, MINI_NOTCHES, x, y, end, WIDTH_MINI, 0, 0, 0, end, WIDTH_MINI,
				LENGTH_MINI, 2 * WIDTH_MINI, BlitFloat.NO_TINT);
		BlitFloat.blit(poseStack, mc, MINI_NOTCHES, x + end, y, LENGTH_MINI - end, WIDTH_MINI, 0,
				end, WIDTH_MINI, LENGTH_MINI - end, WIDTH_MINI, LENGTH_MINI, 2 * WIDTH_MINI, BlitFloat.NO_TINT);
	}
}
