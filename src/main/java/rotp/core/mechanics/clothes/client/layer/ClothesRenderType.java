package rotp.core.mechanics.clothes.client.layer;

import java.util.function.Function;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.Util;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/**
 * The official {@link RenderType#entityCutoutNoCull} with a constant depth bias of two steps toward the camera, for the
 * clothes cubes that lie on the skin's own boxes. Sodium computes the corners of the skin's vanilla cubes in its own way
 * and leaves the clothes to CustomModelCube, so the two round apart and flicker; Iris draws cut-out types before the
 * translucent player skin, so there the later skin won. The bias has no slope term, so every clothes polygon moves by
 * the same amount and the nested layers keep their order. Overlays that belong above flat clothes use a bias of four.
 */
final class ClothesRenderType extends RenderType {
	static final float DEPTH_BIAS_UNITS = -2.0F;
	private static final LayeringStateShard DEPTH_BIAS = new LayeringStateShard("jojo_clothes_depth_bias", () -> {
		RenderSystem.polygonOffset(0.0F, DEPTH_BIAS_UNITS);
		RenderSystem.enablePolygonOffset();
	}, () -> {
		RenderSystem.polygonOffset(0.0F, 0.0F);
		RenderSystem.disablePolygonOffset();
	});
	private static final Function<ResourceLocation, RenderType> BIASED_CUTOUT_NO_CULL = Util.memoize(texture -> create(
			"jojo_clothes", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, false,
			CompositeState.builder()
					.setShaderState(RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER)
					.setTextureState(new TextureStateShard(texture, false, false))
					.setTransparencyState(NO_TRANSPARENCY)
					.setCullState(NO_CULL)
					.setLightmapState(LIGHTMAP)
					.setOverlayState(OVERLAY)
					.setLayeringState(DEPTH_BIAS)
					.createCompositeState(true)));

	private ClothesRenderType() {
		super("jojo_clothes_types", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, false, false,
				() -> {}, () -> {});
	}

	static RenderType get(ResourceLocation texture) {
		return BIASED_CUTOUT_NO_CULL.apply(texture);
	}
}
