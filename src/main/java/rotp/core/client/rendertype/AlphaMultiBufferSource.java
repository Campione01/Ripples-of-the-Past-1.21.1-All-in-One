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
		if (alphaMultiplier < 1.0F && (renderType == Sheets.solidBlockSheet()
				|| renderType == Sheets.cutoutBlockSheet()
				|| renderType == Sheets.translucentItemSheet()
				|| renderType == Sheets.translucentCullBlockSheet())) {
			return ModRenderTypes.standTranslucent(TextureAtlas.LOCATION_BLOCKS);
		}
		return renderType;
	}
}
