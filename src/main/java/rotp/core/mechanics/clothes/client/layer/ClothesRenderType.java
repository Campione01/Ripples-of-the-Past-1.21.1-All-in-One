package rotp.core.mechanics.clothes.client.layer;

import java.util.function.Function;

import rotp.core.modcompat.RenderHook;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.Util;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/**
 * Without Iris the clothes draw with the official {@link RenderType#entityCutoutNoCull}. Iris (loaded, shaders on or
 * off) draws cut-out types before the translucent player skin, so on the clothes cubes that lie on the skin's own
 * boxes the later skin won the equal depth. Under Iris the same type gets a constant depth bias of two steps: no slope
 * term, so every clothes polygon moves by the same amount and the nested layers keep their order.
 */
final class ClothesRenderType extends RenderType {
	static final float DEPTH_BIAS_UNITS = -2.0F;
	private static final LayeringStateShard IRIS_DEPTH_BIAS = new LayeringStateShard("jojo_clothes_iris_depth_bias", () -> {
		RenderSystem.polygonOffset(0.0F, DEPTH_BIAS_UNITS);
		RenderSystem.enablePolygonOffset();
	}, () -> {
		RenderSystem.polygonOffset(0.0F, 0.0F);
		RenderSystem.disablePolygonOffset();
	});
	private static final Function<ResourceLocation, RenderType> IRIS_CUTOUT_NO_CULL = Util.memoize(texture -> create(
			"jojo_clothes_iris", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, false,
			CompositeState.builder()
					.setShaderState(RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER)
					.setTextureState(new TextureStateShard(texture, false, false))
					.setTransparencyState(NO_TRANSPARENCY)
					.setCullState(NO_CULL)
					.setLightmapState(LIGHTMAP)
					.setOverlayState(OVERLAY)
					.setLayeringState(IRIS_DEPTH_BIAS)
					.createCompositeState(true)));

	private ClothesRenderType() {
		super("jojo_clothes_types", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, false, false,
				() -> {}, () -> {});
	}

	static RenderType get(ResourceLocation texture) {
		return RenderHook.isLoaded("iris") ? IRIS_CUTOUT_NO_CULL.apply(texture) : RenderType.entityCutoutNoCull(texture);
	}
}
