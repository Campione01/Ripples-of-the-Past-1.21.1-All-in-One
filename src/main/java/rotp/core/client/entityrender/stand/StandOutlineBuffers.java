package rotp.core.client.entityrender.stand;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.client.rendertype.SurfaceVertexConsumer;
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
public final class StandOutlineBuffers implements MultiBufferSource {
	private static final int WHITE_RGB = 0xFFFFFF;
	/** A line has no opacity: round a fainter afterimage than this it would run round nothing one can see. */
	static final float FAINTEST_LINED_SWING = 0.25F;
	private static boolean drawsFaintSwing;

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

	/**
	 * What is drawn from here to {@link #endSwing} is one barrage afterimage, its arm or the weapon in it: it is in the line
	 * only from {@link #FAINTEST_LINED_SWING} on. How it is drawn itself does not change. Render thread.
	 *
	 * @param opacity the swing's own, 0 to 1, without the Stand's
	 */
	public static void beginSwing(float opacity) {
		drawsFaintSwing = opacity < FAINTEST_LINED_SWING;
	}

	public static void endSwing() {
		drawsFaintSwing = false;
	}

	@Override
	public VertexConsumer getBuffer(RenderType renderType) {
		if (renderType.isOutline()) {
			return new SurfaceVertexConsumer(new Line(outlineBuffer(renderType)));
		}
		VertexConsumer buffer = drawn.getBuffer(renderType);
		return renderType.outline()
				.map(outlineType -> lined(outlineBuffer(outlineType), buffer))
				.orElse(buffer);
	}

	// Sodium writes past a consumer's own methods where it can: the outer one takes such a write apart again for the line
	static VertexConsumer lined(VertexConsumer outline, VertexConsumer drawn) {
		return new SurfaceVertexConsumer(VertexMultiConsumer.create(new Line(outline), drawn));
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

	/** The outline buffer, but for the swings too faint for a line. Asked at each vertex: one buffer takes the arms and all swings. */
	private record Line(VertexConsumer outline) implements VertexConsumer {
		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			if (!drawsFaintSwing) {
				outline.addVertex(x, y, z);
			}
			return this;
		}

		@Override
		public VertexConsumer setColor(int red, int green, int blue, int alpha) {
			if (!drawsFaintSwing) {
				outline.setColor(red, green, blue, alpha);
			}
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			if (!drawsFaintSwing) {
				outline.setUv(u, v);
			}
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			if (!drawsFaintSwing) {
				outline.setUv1(u, v);
			}
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			if (!drawsFaintSwing) {
				outline.setUv2(u, v);
			}
			return this;
		}

		@Override
		public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
			if (!drawsFaintSwing) {
				outline.setNormal(normalX, normalY, normalZ);
			}
			return this;
		}
	}
}
