package rotp.core.subsystems.soul.client;

import java.util.function.Function;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;

import rotp.core.core.JojoMod;

import net.minecraft.Util;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/**
 * The golden ascension's light (its source, veil, filaments and the soul's glow; and, from the glow atlas, the light the
 * clouds give off as they fade), screened onto what lies behind it (ONE, ONE_MINUS_SRC_COLOR) through the eyes shader,
 * without depth write or culling. The light's atlas cells hold premultiplied colours and its quads premultiplied vertex
 * colours, so the shader's output is the light itself: against a night sky it adds on as light does and never turns a
 * faint gold grey or brown, as blending it over the sky did; against a bright sky it tops out instead of burning white.
 * The target's alpha is kept. One type per atlas. Under an Iris shader pack, which would draw it with its own program and
 * blend, its batches go the late way instead (SoulPackLate): the same light, drawn after the pack's final image.
 */
final class SoulLightRenderType extends RenderType {
	static final RenderStateShard.TransparencyStateShard SCREENED_LIGHT =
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
	private static final RenderStateShard.ShaderStateShard LATE_PROGRAM =
			new RenderStateShard.ShaderStateShard(SoulPackLate::program);
	private static final Function<ResourceLocation, RenderType> TYPES = Util.memoize(texture -> new SoulLightRenderType(
			create(JojoMod.MOD_ID + ":soul_light", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false,
					false, RenderType.CompositeState.builder()
							.setShaderState(RENDERTYPE_EYES_SHADER)
							.setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
							.setTransparencyState(SCREENED_LIGHT)
							.setCullState(NO_CULL)
							.setWriteMaskState(COLOR_WRITE)
							.createCompositeState(false)),
			create(JojoMod.MOD_ID + ":soul_light_late", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false,
					false, RenderType.CompositeState.builder()
							.setShaderState(LATE_PROGRAM)
							.setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
							.setTransparencyState(SCREENED_LIGHT)
							.setDepthTestState(NO_DEPTH_TEST)
							.setCullState(NO_CULL)
							.setWriteMaskState(COLOR_WRITE)
							.createCompositeState(false))));

	private static final RenderStateShard.ShaderStateShard FORM_PROGRAM =
			new RenderStateShard.ShaderStateShard(SoulPackLate::formProgram);
	/** A soul's form for its depth alone, cut out as RenderType.itemEntityTranslucentCull cuts it. */
	private static final Function<ResourceLocation, RenderType> FORM_DEPTHS = Util.memoize(texture ->
			create(JojoMod.MOD_ID + ":soul_form_depth", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false,
					false, RenderType.CompositeState.builder()
							.setShaderState(FORM_PROGRAM)
							.setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
							.setDepthTestState(NO_DEPTH_TEST)
							.setLightmapState(LIGHTMAP)
							.createCompositeState(false)));

	private final RenderType direct;
	private final RenderType late;

	private SoulLightRenderType(RenderType direct, RenderType late) {
		super(JojoMod.MOD_ID + ":soul_light", direct.format(), direct.mode(), direct.bufferSize(), direct.affectsCrumbling(),
				direct.sortOnUpload(), direct::setupRenderState, direct::clearRenderState);
		this.direct = direct;
		this.late = late;
	}

	static RenderType of(ResourceLocation texture) {
		return TYPES.apply(texture);
	}

	static RenderType formDepth(ResourceLocation texture) {
		return FORM_DEPTHS.apply(texture);
	}

	@Override
	public void draw(MeshData meshData) {
		if (SoulPackLate.takes()) {
			SoulPackLate.keep(meshData, late);
		}
		else {
			direct.draw(meshData);
		}
	}
}
