package rotp.core.client.rendertype;

import java.util.function.Function;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.Util;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

public class CustomRenderType extends RenderType {
	private static final float SKIN_OVERLAY_UNITS = -4.0F;
	static final LayeringStateShard SKIN_OVERLAY_DEPTH_BIAS =
			new LayeringStateShard("jojo_skin_overlay_depth_bias", () -> {
				RenderSystem.polygonOffset(0.0F, SKIN_OVERLAY_UNITS);
				RenderSystem.enablePolygonOffset();
			}, () -> {
				RenderSystem.polygonOffset(0.0F, 0.0F);
				RenderSystem.disablePolygonOffset();
			});
	private static final Function<ResourceLocation, RenderType> SKIN_OVERLAY = Util.memoize(texture -> create(
			"jojo_skin_overlay", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, true,
			CompositeState.builder()
					.setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
					.setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
					.setTransparencyState(TRANSLUCENT_TRANSPARENCY)
					.setCullState(NO_CULL)
					.setLightmapState(LIGHTMAP)
					.setOverlayState(OVERLAY)
					.setLayeringState(SKIN_OVERLAY_DEPTH_BIAS)
					.createCompositeState(true)));
	// Named as vanilla names them: rotp-d4c leaves glows alone by these names.
	private static final Function<ResourceLocation, RenderType> SKIN_OVERLAY_GLOW = Util.memoize(texture -> create(
			"eyes", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, true,
			CompositeState.builder()
					.setShaderState(RENDERTYPE_EYES_SHADER)
					.setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
					.setTransparencyState(ADDITIVE_TRANSPARENCY)
					.setWriteMaskState(COLOR_WRITE)
					.setLayeringState(SKIN_OVERLAY_DEPTH_BIAS)
					.createCompositeState(false)));

	private CustomRenderType(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
			boolean affectsCrumbling, boolean sortOnUpload, Runnable setupState, Runnable clearState) {
		super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
	}

	/**
	 * {@link RenderType#entityTranslucent} for an overlay drawn on the skin's own model that also covers clothes lying
	 * flat on the skin: a constant depth bias of four steps, past the clothes' two. Without a slope term it never comes
	 * through clothes that stand off the skin.
	 */
	public static RenderType skinOverlay(ResourceLocation texture) {
		return SKIN_OVERLAY.apply(texture);
	}

	/** {@link RenderType#eyes} with the depth bias of {@link #skinOverlay}. */
	public static RenderType skinOverlayGlow(ResourceLocation texture) {
		return SKIN_OVERLAY_GLOW.apply(texture);
	}

	/** {@link RenderType#energySwirl} with the depth bias of {@link #skinOverlay}. */
	public static RenderType skinOverlaySwirl(ResourceLocation texture, float u, float v) {
		return create("energy_swirl", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, true,
				CompositeState.builder()
						.setShaderState(RENDERTYPE_ENERGY_SWIRL_SHADER)
						.setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
						.setTexturingState(new RenderStateShard.OffsetTexturingStateShard(u, v))
						.setTransparencyState(ADDITIVE_TRANSPARENCY)
						.setCullState(NO_CULL)
						.setLightmapState(LIGHTMAP)
						.setOverlayState(OVERLAY)
						.setLayeringState(SKIN_OVERLAY_DEPTH_BIAS)
						.createCompositeState(false));
	}

	public static RenderType goldExperienceLifeformOverlay(ResourceLocation overlayTexture, float xScale, float yScale) {
		CompositeState state = CompositeState.builder()
				.setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
				.setTextureState(new RenderStateShard.TextureStateShard(overlayTexture, false, false))
				.setTexturingState(new ScaledTexturingState(xScale, yScale))
				.setTransparencyState(TRANSLUCENT_TRANSPARENCY)
				.setCullState(NO_CULL)
				.setLightmapState(LIGHTMAP)
				.setOverlayState(OVERLAY)
				.createCompositeState(false);
		return create("jojo_ge_lifeform_overlay", DefaultVertexFormat.NEW_ENTITY,
				VertexFormat.Mode.QUADS, 256, true, true, state);
	}

	public static RenderType hamonProjectileShield(ResourceLocation texture) {
		CompositeState state = CompositeState.builder()
				.setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
				.setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
				.setTransparencyState(TRANSLUCENT_TRANSPARENCY)
				.setCullState(NO_CULL)
				.setLightmapState(LIGHTMAP)
				.setOverlayState(OVERLAY)
				.createCompositeState(false);
		return create("jojo_hamon_projectile_shield", DefaultVertexFormat.NEW_ENTITY,
				VertexFormat.Mode.QUADS, 256, true, true, state);
	}
}
