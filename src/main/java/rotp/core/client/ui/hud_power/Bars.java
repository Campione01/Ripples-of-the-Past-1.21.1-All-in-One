package rotp.core.client.ui.hud_power;

import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.core.JojoMod;
import rotp.core.compat.v1_21_4.missingmethods.ARGB;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/**
 * The official 1.21.1 port's bars (textures/hud/bars, its sizes): the classic look's, and every bar an add-on draws
 * through this API. The R775 look draws its own ({@link SteelBars}).
 */
public class Bars {
	public static final int HORIZONTAL_LENGTH = 202;
	public static final int HORIZONTAL_WIDTH = 8;
	public static final int HORIZONTAL_LENGTH_MINI = 152;
	public static final int HORIZONTAL_WIDTH_MINI = 5;
	public static final int VERTICAL_HEIGHT = 102;
	public static final int VERTICAL_WIDTH = 8;
	public static final int VERTICAL_HEIGHT_MINI = 77;
	public static final int VERTICAL_WIDTH_MINI = 5;
	
	public static final ResourceLocation BAR_HORIZONTAL_EMPTY = JojoMod.resLoc("textures/hud/bars/bar_horizontal_empty.png");
	public static final ResourceLocation BAR_HORIZONTAL_SCALE = JojoMod.resLoc("textures/hud/bars/bar_horizontal_scale.png");
	public static final ResourceLocation BAR_HORIZONTAL_MINI_EMPTY = JojoMod.resLoc("textures/hud/bars/bar_horizontal_mini_empty.png");
	public static final ResourceLocation BAR_HORIZONTAL_MINI_SCALE = JojoMod.resLoc("textures/hud/bars/bar_horizontal_mini_scale.png");
	public static final ResourceLocation BAR_VERTICAL_EMPTY = JojoMod.resLoc("textures/hud/bars/bar_vertical_empty.png");
	public static final ResourceLocation BAR_VERTICAL_SCALE = JojoMod.resLoc("textures/hud/bars/bar_vertical_scale.png");
	public static final ResourceLocation BAR_VERTICAL_MINI_EMPTY = JojoMod.resLoc("textures/hud/bars/bar_vertical_mini_empty.png");
	public static final ResourceLocation BAR_VERTICAL_MINI_SCALE = JojoMod.resLoc("textures/hud/bars/bar_vertical_mini_scale.png");
	
	public static final ResourceLocation BAR_HORIZONTAL_FILL = JojoMod.resLoc("textures/hud/bars/bar_horizontal_fill.png");
	public static final ResourceLocation BAR_HORIZONTAL_MINI_FILL = JojoMod.resLoc("textures/hud/bars/bar_horizontal_mini_fill.png");
	public static final ResourceLocation BAR_VERTICAL_FILL = JojoMod.resLoc("textures/hud/bars/bar_vertical_fill.png");
	public static final ResourceLocation BAR_VERTICAL_MINI_FILL = JojoMod.resLoc("textures/hud/bars/bar_vertical_mini_fill.png");

	
	public static void renderHorizontalBar(PoseStack poseStack, float x, float y, 
			float barFill, int fillTint, float alpha) {
		renderHorizontalBar(poseStack, x, y, barFill, BAR_HORIZONTAL_FILL, fillTint, alpha);
	}
	
	public static void renderHorizontalBar(PoseStack poseStack, float x, float y, float barFill, 
			ResourceLocation barFillSprite, int fillTint, float alpha) {
		_renderHorizontalBar(poseStack, x, y, barFill, 
				HORIZONTAL_LENGTH, HORIZONTAL_WIDTH, BAR_HORIZONTAL_EMPTY, BAR_HORIZONTAL_SCALE, 
				barFillSprite, fillTint, alpha);
	}

	public static void renderHorizontalBarWithTranslucent(PoseStack poseStack, float x, float y,
			float barFill, float translucentFill, ResourceLocation barFillSprite, int fillTint, float alpha) {
		_renderHorizontalBarWithTranslucent(poseStack, x, y, barFill, translucentFill,
				HORIZONTAL_LENGTH, HORIZONTAL_WIDTH, BAR_HORIZONTAL_EMPTY, BAR_HORIZONTAL_SCALE,
				barFillSprite, fillTint, alpha);
	}
	
	public static void renderHorizontalBarMini(PoseStack poseStack, float x, float y, 
			float barFill, int fillTint, float alpha) {
		renderHorizontalBarMini(poseStack, x, y, barFill, BAR_HORIZONTAL_MINI_FILL, fillTint, alpha);
	}
	
	public static void renderHorizontalBarMini(PoseStack poseStack, float x, float y, float barFill, 
			ResourceLocation barFillSprite, int fillTint, float alpha) {
		_renderHorizontalBar(poseStack, x, y, barFill, 
				HORIZONTAL_LENGTH_MINI, HORIZONTAL_WIDTH_MINI, BAR_HORIZONTAL_MINI_EMPTY, BAR_HORIZONTAL_MINI_SCALE, 
				barFillSprite, fillTint, alpha);
	}
	
	/** The mini bar textures' ends keep these many pixels when {@link #renderHorizontalBarMini(PoseStack, float, float, float, float, float, int, float)} draws them at another length. */
	public static final int HORIZONTAL_MINI_END = 6;

	/**
	 * The mini bar at any length: its empty frame, 0..{@code translucentFill} of it in {@code fillTint} at 40% (as
	 * {@link #renderHorizontalBarWithTranslucent}) and 0..{@code barFill} solid. Draws no scale: a caller marks its
	 * own steps. The frame is hollow, so on paper fill its middle first. The caller sets the blend state, as for the
	 * other bars on a screen.
	 */
	public static void renderHorizontalBarMini(PoseStack poseStack, float x, float y, float length,
			float barFill, float translucentFill, int fillTint, float alpha) {
		renderHorizontalMiniFrame(poseStack, x, y, length, alpha);
		renderHorizontalMiniFill(poseStack, x, y, length, 0, translucentFill, ARGB.color(alpha * 0.4F, fillTint));
		renderHorizontalMiniFill(poseStack, x, y, length, 0, barFill, ARGB.color(alpha, fillTint));
	}

	/** The mini bar's empty frame at any length. */
	public static void renderHorizontalMiniFrame(PoseStack poseStack, float x, float y, float length, float alpha) {
		blitStretched(poseStack, BAR_HORIZONTAL_MINI_EMPTY, x, y, length, 0, length, ARGB.white(alpha));
	}

	/** The part {@code fromFill}..{@code toFill} (0..1) of a mini bar's fill at any length, in {@code color} (ARGB). */
	public static void renderHorizontalMiniFill(PoseStack poseStack, float x, float y, float length,
			float fromFill, float toFill, int color) {
		float from = BarSlices.fillEnd(length, fromFill);
		float to = BarSlices.fillEnd(length, toFill);
		blitStretched(poseStack, BAR_HORIZONTAL_MINI_FILL, x, y, length, from, to, color);
	}

	private static void blitStretched(PoseStack poseStack, ResourceLocation texture, float x, float y, float length,
			float from, float to, int color) {
		Minecraft mc = Minecraft.getInstance();
		for (BarSlices.Slice slice : BarSlices.of(length, HORIZONTAL_LENGTH_MINI, HORIZONTAL_MINI_END, from, to)) {
			BlitFloat.blit(poseStack, mc, texture,
					x + slice.x(), y, slice.width(), HORIZONTAL_WIDTH_MINI, 0,
					slice.u(), 0, slice.uWidth(), HORIZONTAL_WIDTH_MINI, HORIZONTAL_LENGTH_MINI, HORIZONTAL_WIDTH_MINI,
					color);
		}
	}

	/**
	 * The housing {@code barEmpty}, then {@code barFillSprite} up to {@code barFill} and {@code barScale} when given. Its
	 * first blit draws the housing alone: add-ons hook it (the Ultimate Lifeform's border tint), and the R775 bars
	 * ({@link SteelBars}) draw their housing through it too.
	 */
	public static void _renderHorizontalBar(PoseStack poseStack, float x, float y, float barFill,
			float length, float width, ResourceLocation barEmpty, ResourceLocation barScale,
			ResourceLocation barFillSprite, int fillTint, float alpha) {
		int colorMain = ARGB.white(alpha);
		Minecraft mc = Minecraft.getInstance();
		BlitFloat.blit(poseStack, mc, barEmpty,
				x, y, length, width, 0,
				colorMain);
		blitHorizontalFill(poseStack, mc, x, y, barFill, length, width, barFillSprite, ARGB.color(alpha, fillTint));
		if (barScale != null) {
			BlitFloat.blit(poseStack, mc, barScale,
					x, y, length, width, 0,
					colorMain);
		}
	}

	/** The shrinking bar's ends keep these many pixels; its middle stretches or shrinks. */
	public static final int HORIZONTAL_SHRINK_END = 6;

	/**
	 * The official HamonEnergyBar.renderShrinkingHorizontalBar: the bar at {@code barLengthFactor} of its length (its ends
	 * kept, its middle cut), filled to {@code barFill} of that length, its scale cut at its end.
	 */
	public static void renderShrinkingHorizontalBar(PoseStack poseStack, float x, float y,
			float barFill, float barLengthFactor, ResourceLocation barFillSprite, int fillTint, float alpha) {
		float length = HORIZONTAL_LENGTH;
		float width = HORIZONTAL_WIDTH;
		int colorMain = ARGB.white(alpha);
		Minecraft mc = Minecraft.getInstance();
		float fullLength = shrunkLength(barLengthFactor);
		if (fullLength <= 0) {
			return;
		}
		float lengthLeft = Math.min(fullLength / 2, HORIZONTAL_SHRINK_END);
		// the official measured the right end on the whole bar, which runs it over the left one under 12 px
		float lengthRight = Math.min(fullLength - lengthLeft, HORIZONTAL_SHRINK_END);
		float lengthMiddle = fullLength - lengthLeft - lengthRight;
		BlitFloat.blit(poseStack, mc, BAR_HORIZONTAL_EMPTY,
				x, y, lengthLeft, width, 0,
				0, 0, lengthLeft, width, length, width,
				colorMain);
		if (lengthMiddle > 0) {
			BlitFloat.blit(poseStack, mc, BAR_HORIZONTAL_EMPTY,
					x + lengthLeft, y, lengthMiddle, width, 0,
					lengthLeft, 0, lengthMiddle, width, length, width,
					colorMain);
		}
		BlitFloat.blit(poseStack, mc, BAR_HORIZONTAL_EMPTY,
				x + fullLength - lengthRight, y, lengthRight, width, 0,
				length - lengthRight, 0, lengthRight, width, length, width,
				colorMain);
		float safeFill = Math.max(0.0F, Math.min(1.0F, barFill));
		if (safeFill > 0.0F) {
			float fillULength = (fullLength - 2) * safeFill + 1;
			BlitFloat.blit(poseStack, mc, barFillSprite,
					x, y, fillULength, width, 0,
					0, 0, fillULength, width, length, width,
					ARGB.color(alpha, fillTint));
		}
		BlitFloat.blit(poseStack, mc, BAR_HORIZONTAL_SCALE,
				x, y, fullLength, width, 0,
				0, 0, fullLength, width, length, width,
				colorMain);
	}

	/** How long the shrinking bar is at {@code barLengthFactor} (0..1) of the whole. */
	public static float shrunkLength(float barLengthFactor) {
		return HORIZONTAL_LENGTH * Math.max(0.0F, Math.min(1.0F, barLengthFactor));
	}

	private static void _renderHorizontalBarWithTranslucent(PoseStack poseStack, float x, float y,
			float barFill, float translucentFill, float length, float width, ResourceLocation barEmpty,
			ResourceLocation barScale, ResourceLocation barFillSprite, int fillTint, float alpha) {
		int colorMain = ARGB.white(alpha);
		Minecraft mc = Minecraft.getInstance();
		BlitFloat.blit(poseStack, mc, barEmpty,
				x, y, length, width, 0,
				colorMain);
		blitHorizontalFill(poseStack, mc, x, y, translucentFill, length, width, barFillSprite,
				ARGB.color(alpha * 0.4F, fillTint));
		blitHorizontalFill(poseStack, mc, x, y, barFill, length, width, barFillSprite,
				ARGB.color(alpha, fillTint));
		BlitFloat.blit(poseStack, mc, barScale,
				x, y, length, width, 0,
				colorMain);
	}

	private static void blitHorizontalFill(PoseStack poseStack, Minecraft mc, float x, float y, float barFill,
			float length, float width, ResourceLocation barFillSprite, int colorFill) {
		float safeFill = Math.max(0.0F, Math.min(1.0F, barFill));
		if (safeFill <= 0.0F) {
			return;
		}
		float fillULength = (length - 2) * safeFill + 1;
		BlitFloat.blit(poseStack, mc, barFillSprite,
				x, y, fillULength, width, 0,
				0, 0, fillULength, width, length, width,
				colorFill);
	}
	
	
	public static void renderVerticalBar(PoseStack poseStack, float x, float y, float barFill, int fillTint) {
		renderVerticalBar(poseStack, x, y, barFill, BAR_VERTICAL_FILL, fillTint);
	}
	
	public static void renderVerticalBar(PoseStack poseStack, float x, float y, float barFill, ResourceLocation barFillSprite, int fillTint) {
		_renderVerticalBar(poseStack, x, y, barFill, 
				VERTICAL_HEIGHT, VERTICAL_WIDTH, BAR_VERTICAL_EMPTY, BAR_VERTICAL_SCALE, 
				barFillSprite, fillTint);
	}
	
	public static void renderVerticalBarMini(PoseStack poseStack, float x, float y, float barFill, int fillTint) {
		renderVerticalBarMini(poseStack, x, y, barFill, BAR_VERTICAL_MINI_FILL, fillTint);
	}
	
	public static void renderVerticalBarMini(PoseStack poseStack, float x, float y, float barFill, ResourceLocation barFillSprite, int fillTint) {
		_renderVerticalBar(poseStack, x, y, barFill, 
				VERTICAL_HEIGHT_MINI, VERTICAL_WIDTH_MINI, BAR_VERTICAL_MINI_EMPTY, BAR_VERTICAL_MINI_SCALE, 
				barFillSprite, fillTint);
	}
	
	public static void _renderVerticalBar(PoseStack poseStack, float x, float y, float barFill, 
			float height, float width, ResourceLocation barEmpty, ResourceLocation barScale, 
			ResourceLocation barFillSprite, int fillTint) {
		Minecraft mc = Minecraft.getInstance();
		BlitFloat.blit(poseStack, mc, barEmpty, 
				x, y, width, height, 0, 
				BlitFloat.NO_TINT);
		float fillVHeight = (height - 2) * barFill + 1;
		BlitFloat.blit(poseStack, mc, barFillSprite, 
				x, y, width, fillVHeight, 0, 
				0, height - fillVHeight, width, fillVHeight, width, height, 
				fillTint);
		BlitFloat.blit(poseStack, mc, barScale, 
				x, y, width, height, 0, 
				BlitFloat.NO_TINT);
	}
}
