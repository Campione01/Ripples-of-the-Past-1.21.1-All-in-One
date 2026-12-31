package rotp.core.impl.powers.hamon.sunburst.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;

import rotp.core.core.JojoMod;

import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/**
 * The light out of a body: its picture's colours are premultiplied and go through the eyes shader, without depth write or
 * culling. Glows are screened onto what lies behind them, so many of them never burn it white; beams lay their own colour
 * over it as far as they are solid, or their golden seam would be lost against a bright sky. Under an Iris shader pack, which
 * would draw either with its own program and blend, the batches are kept and drawn after the pack's final image
 * (SunburstLightLate).
 */
final class SunburstLightType extends RenderType {
	private static final ResourceLocation PICTURE = JojoMod.resLoc("textures/entity/sunburst/light.png");
	private static final ResourceLocation FLASH_PICTURE = JojoMod.resLoc("textures/entity/sunburst/flash.png");

	private static final RenderStateShard.TransparencyStateShard SCREENED = blend("sunburst_glow",
			GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
	private static final RenderStateShard.TransparencyStateShard PREMULTIPLIED = blend("sunburst_beam",
			GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);

	static final RenderType GLOW = of("sunburst_glow", PICTURE, SCREENED);
	static final RenderType BEAM = of("sunburst_beam", PICTURE, PREMULTIPLIED);
	static final RenderType FLASH = of("sunburst_flash", FLASH_PICTURE, PREMULTIPLIED);

	private final RenderType direct;
	private final RenderType late;

	private SunburstLightType(String name, RenderType direct, RenderType late) {
		super(JojoMod.MOD_ID + ":" + name, direct.format(), direct.mode(), direct.bufferSize(), direct.affectsCrumbling(),
				direct.sortOnUpload(), direct::setupRenderState, direct::clearRenderState);
		this.direct = direct;
		this.late = late;
	}

	private static RenderStateShard.TransparencyStateShard blend(String name, GlStateManager.DestFactor behind) {
		return new RenderStateShard.TransparencyStateShard(JojoMod.MOD_ID + ":" + name, () -> {
			RenderSystem.enableBlend();
			// the target's own alpha is kept
			RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, behind,
					GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
		}, () -> {
			RenderSystem.disableBlend();
			RenderSystem.defaultBlendFunc();
		});
	}

	private static RenderType of(String name, ResourceLocation picture, RenderStateShard.TransparencyStateShard blend) {
		RenderStateShard.TextureStateShard texture = new RenderStateShard.TextureStateShard(picture, true, false);
		return new SunburstLightType(name,
				create(JojoMod.MOD_ID + ":" + name, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, false,
						RenderType.CompositeState.builder()
								.setShaderState(RENDERTYPE_EYES_SHADER)
								.setTextureState(texture)
								.setTransparencyState(blend)
								.setCullState(NO_CULL)
								.setWriteMaskState(COLOR_WRITE)
								.createCompositeState(false)),
				create(JojoMod.MOD_ID + ":" + name + "_late", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, false,
						RenderType.CompositeState.builder()
								.setShaderState(new RenderStateShard.ShaderStateShard(SunburstLightLate::program))
								.setTextureState(texture)
								.setTransparencyState(blend)
								.setDepthTestState(NO_DEPTH_TEST)
								.setCullState(NO_CULL)
								.setWriteMaskState(COLOR_WRITE)
								.createCompositeState(false)));
	}

	@Override
	public void draw(MeshData meshData) {
		if (SunburstLightLate.takes()) {
			SunburstLightLate.keep(meshData, late);
		}
		else {
			direct.draw(meshData);
		}
	}
}
