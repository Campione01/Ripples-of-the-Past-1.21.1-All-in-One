package rotp.core.client.rendertype;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.util.Mth;

public final class AlphaMultiBufferSource implements MultiBufferSource {
	private final MultiBufferSource source;
	private final float alphaMultiplier;
	@Nullable private RenderType lastType;

	private AlphaMultiBufferSource(MultiBufferSource source, float alphaMultiplier) {
		this.source = source;
		this.alphaMultiplier = Mth.clamp(alphaMultiplier, 0.0F, 1.0F);
	}

	public static MultiBufferSource wrap(MultiBufferSource source, float alphaMultiplier) {
		return new AlphaMultiBufferSource(source, alphaMultiplier);
	}

	/** What {@code source} multiplies the alpha of all drawn through it by: 1 for a source that is not a wrap. */
	public static float alphaOf(MultiBufferSource source) {
		return source instanceof AlphaMultiBufferSource alpha ? alpha.alphaMultiplier : 1.0F;
	}

	/** The type last drawn in through {@code source}; null for a source that is not a wrap, and before the first one. */
	@Nullable
	public static RenderType lastTypeOf(MultiBufferSource source) {
		return source instanceof AlphaMultiBufferSource alpha ? alpha.lastType : null;
	}

	@Override
	public VertexConsumer getBuffer(RenderType renderType) {
		lastType = ModRenderTypes.overLayeredPart(alphaCompatibleRenderType(renderType));
		return new AlphaVertexConsumer(source.getBuffer(lastType), alphaMultiplier);
	}

	private RenderType alphaCompatibleRenderType(RenderType renderType) {
		return alphaMultiplier < 1.0F && isItemSheet(renderType) ? ModRenderTypes.standTranslucent(TextureAtlas.LOCATION_BLOCKS) : renderType;
	}

	private static boolean isItemSheet(RenderType renderType) {
		return renderType == Sheets.solidBlockSheet()
				|| renderType == Sheets.cutoutBlockSheet()
				|| renderType == Sheets.translucentItemSheet()
				|| renderType == Sheets.translucentCullBlockSheet();
	}

	/**
	 * For copies of an item that are drawn one after another, each at an opacity of its own: what they draw from the item
	 * sheets is one surface, where {@link #wrap} would make a surface for each.
	 */
	public static final class FadingCopies implements MultiBufferSource {
		private final MultiBufferSource source;
		private float alphaMultiplier = 1.0F;
		@Nullable private VertexConsumer itemSheets;

		public FadingCopies(MultiBufferSource source) {
			this.source = source;
		}

		/** Begins the next copy. */
		public void next(float alphaMultiplier) {
			this.alphaMultiplier = alphaMultiplier;
		}

		@Override
		public VertexConsumer getBuffer(RenderType renderType) {
			if (!isItemSheet(renderType)) {
				// asking the source for another type may end the shared one
				itemSheets = null;
				return new AlphaVertexConsumer(source.getBuffer(renderType), alphaMultiplier);
			}
			if (itemSheets == null) {
				itemSheets = source.getBuffer(ModRenderTypes.standTranslucent(TextureAtlas.LOCATION_BLOCKS));
			}
			return new AlphaVertexConsumer(itemSheets, alphaMultiplier);
		}
	}
}
