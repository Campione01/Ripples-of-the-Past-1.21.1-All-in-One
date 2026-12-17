package rotp.core.subsystems.soul.client;

import java.util.function.Function;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import rotp.core.core.JojoMod;

import net.minecraft.Util;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/**
 * The golden ascension's light (its source, veil, filaments and the soul's glow; and, from the glow atlas, the light the
 * clouds give off as they fade), screened onto what lies behind it (ONE, ONE_MINUS_SRC_COLOR) through the eyes shader
 * (Iris: spidereyes), without depth write or culling. The light's atlas cells hold premultiplied colours and its quads
 * premultiplied vertex colours, so the shader's output is the light itself: against a night sky it adds on as light does
 * and never turns a faint gold grey or brown, as blending it over the sky did; against a bright sky it tops out instead
 * of burning white. The target's alpha is kept. One type per atlas.
 */
final class SoulLightRenderType extends RenderType {
	private static final RenderStateShard.TransparencyStateShard SCREENED_LIGHT =
			new RenderStateShard.TransparencyStateShard(JojoMod.MOD_ID + ":soul_light",
					() -> {
						RenderSystem.enableBlend();
						RenderSystem.blendFuncSeparate(
								GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR,
								GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
					}, () -> {
						RenderSystem.disableBlend();
						RenderSystem.defaultBlendFunc();
					});
	private static final Function<ResourceLocation, RenderType> TYPES = Util.memoize(texture -> create(
			JojoMod.MOD_ID + ":soul_light", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, false,
			RenderType.CompositeState.builder()
					.setShaderState(RENDERTYPE_EYES_SHADER)
					.setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
					.setTransparencyState(SCREENED_LIGHT)
					.setCullState(NO_CULL)
					.setWriteMaskState(COLOR_WRITE)
					.createCompositeState(false)));

	@Deprecated
	private SoulLightRenderType(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
			boolean affectsCrumbling, boolean sortOnUpload, Runnable setupState, Runnable clearState) {
		super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
	}

	static RenderType of(ResourceLocation texture) {
		return TYPES.apply(texture);
	}
}
