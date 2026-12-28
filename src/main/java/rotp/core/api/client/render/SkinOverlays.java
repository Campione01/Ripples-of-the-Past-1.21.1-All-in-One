package rotp.core.api.client.render;

import rotp.core.client.rendertype.CustomRenderType;
import rotp.core.client.rendertype.ModRenderTypes;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/**
 * Render types for a layer drawn on the skin's own model that must also cover clothes lying flat on the skin: a wound, a
 * mark, a changed skin. Clothes stand two constant depth steps in front of the skin (glPolygonOffset without a slope
 * term); these types stand four, and never come through raised clothes. Between two such layers the later draw wins.
 *
 * <p>A layer lifted off the skin by a tenth of a pixel or more does not need them, and a disguise that replaces the whole
 * body must not use them: it says whose clothes it shows through {@link ClothesLookPolicies}.</p>
 */
public final class SkinOverlays {
	private SkinOverlays() {}

	/** As {@link RenderType#entityTranslucent}. */
	public static RenderType translucent(ResourceLocation texture) {
		return CustomRenderType.skinOverlay(texture);
	}

	/** As {@link RenderType#eyes}. */
	public static RenderType glow(ResourceLocation texture) {
		return CustomRenderType.skinOverlayGlow(texture);
	}

	/** As {@link ModRenderTypes#standTranslucent(ResourceLocation, boolean)}, for a look that is part of a Stand. */
	public static RenderType stand(ResourceLocation texture, boolean outline) {
		return ModRenderTypes.standSkinOverlay(texture, outline, false);
	}

	/** As {@link ModRenderTypes#standTranslucent(ResourceLocation)}. */
	public static RenderType stand(ResourceLocation texture) {
		return stand(texture, true);
	}

	/** As {@link ModRenderTypes#standTranslucentCull(ResourceLocation)}. */
	public static RenderType standCull(ResourceLocation texture) {
		return ModRenderTypes.standSkinOverlay(texture, true, true);
	}

	/** As {@link ModRenderTypes#standEmissiveNoDepthWrite(ResourceLocation)}. */
	public static RenderType standEmissiveNoDepthWrite(ResourceLocation texture) {
		return ModRenderTypes.standSkinOverlayEmissiveNoDepthWrite(texture);
	}
}
