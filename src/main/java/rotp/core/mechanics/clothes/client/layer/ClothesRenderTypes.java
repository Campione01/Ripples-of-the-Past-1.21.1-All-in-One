package rotp.core.mechanics.clothes.client.layer;

import java.util.function.Function;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.Util;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/**
 * Clothes have flat pieces on the skin's own boxes (a jacket on the body), at the skin's depth. Cut out like armour and
 * pulled forward by a polygon offset, so the skin never covers them: a shader pack's entity batching (Iris) draws
 * opaque types before the translucent player skin, which then won the equal depth.
 */
final class ClothesRenderTypes extends RenderType {
	private static final Function<ResourceLocation, RenderType> CLOTHES = Util.memoize(texture -> create(
			"jojo_clothes", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, false,
			CompositeState.builder()
					.setShaderState(RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER)
					.setTextureState(new TextureStateShard(texture, false, false))
					.setTransparencyState(NO_TRANSPARENCY)
					.setCullState(NO_CULL)
					.setLightmapState(LIGHTMAP)
					.setOverlayState(OVERLAY)
					.setLayeringState(POLYGON_OFFSET_LAYERING)
					.createCompositeState(true)));

	private ClothesRenderTypes() {
		super("jojo_clothes_types", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, false, false,
				() -> {}, () -> {});
	}

	static RenderType clothes(ResourceLocation texture) {
		return CLOTHES.apply(texture);
	}
}
