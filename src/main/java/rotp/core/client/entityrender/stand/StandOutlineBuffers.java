package rotp.core.client.entityrender.stand;

import rotp.core.api.client.render.ClientRenderCompatibility;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.FastColor;

/**
 * What a Stand is drawn through while it stands in the view as an outline: as the game does for a glowing entity, all that
 * is drawn and has an outline goes into the outline buffer too, in the Stand's colour. So one line runs around the whole
 * figure, arms, barrage arms and held things included, and none across an arm.
 */
final class StandOutlineBuffers implements MultiBufferSource {
	private static final int WHITE_RGB = 0xFFFFFF;

	private final MultiBufferSource drawn;
	private final OutlineBufferSource outline;
	private final int outlineRgb;
	private final int previousRgb;

	private StandOutlineBuffers(MultiBufferSource drawn, OutlineBufferSource outline, int outlineRgb, int previousRgb) {
		this.drawn = drawn;
		this.outline = outline;
		this.outlineRgb = outlineRgb;
		this.previousRgb = previousRgb;
	}

	/** False where the game draws no outlines at all, and in a shader pack's shadow pass. */
	static boolean available() {
		return Minecraft.getInstance().levelRenderer.shouldShowEntityOutlines() && !ClientRenderCompatibility.isIrisShadowPass();
	}

	/**
	 * Has the game draw the outlines of this frame.
	 *
	 * @param source what the entity is drawn through: the outline buffer itself for one that also glows
	 * @param teamRgb the colour of that glow
	 */
	static MultiBufferSource open(MultiBufferSource source, int outlineRgb, int teamRgb) {
		Minecraft minecraft = Minecraft.getInstance();
		LevelRenderer level = minecraft.levelRenderer;
		level.requestOutlineEffect();
		OutlineBufferSource outline = minecraft.renderBuffers().outlineBufferSource();
		boolean glows = source == outline;
		return new StandOutlineBuffers(glows ? minecraft.renderBuffers().bufferSource() : source, outline, outlineRgb,
				glows ? teamRgb : WHITE_RGB);
	}

	@Override
	public VertexConsumer getBuffer(RenderType renderType) {
		if (renderType.isOutline()) {
			return outlineBuffer(renderType);
		}
		VertexConsumer buffer = drawn.getBuffer(renderType);
		return renderType.outline()
				.map(outlineType -> VertexMultiConsumer.create(outlineBuffer(outlineType), buffer))
				.orElse(buffer);
	}

	private VertexConsumer outlineBuffer(RenderType outlineType) {
		setColor(outlineRgb);
		try {
			return outline.getBuffer(outlineType);
		}
		finally {
			setColor(previousRgb);
		}
	}

	private void setColor(int rgb) {
		outline.setColor(FastColor.ARGB32.red(rgb), FastColor.ARGB32.green(rgb), FastColor.ARGB32.blue(rgb), 255);
	}
}
