package rotp.core.impl.powers.hamon.sunburst.client;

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
 * The light out of a body: its picture's colours are premultiplied and go through the eyes shader, without depth write or
 * culling. Glows are screened onto what lies behind them, so many of them never burn it white; beams lay their own colour
 * over it as far as they are solid, or their golden seam would be lost against a bright sky. Under an Iris shader pack, which
 * would draw either with its own program and blend, the batches are kept and drawn after the pack's final image
 * (SunburstLightLate). The flash of a burst lies over the whole scene: tested against it, the ground would cut it off in a
 * straight line.
 */
final class SunburstLightType extends RenderType {
	private static final ResourceLocation PICTURE = JojoMod.resLoc("textures/entity/sunburst/light.png");
	private static final ResourceLocation FLASH_PICTURE = JojoMod.resLoc("textures/entity/sunburst/flash.png");

	private static final RenderStateShard.TransparencyStateShard SCREENED = blend("sunburst_glow",
			GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
	private static final RenderStateShard.TransparencyStateShard PREMULTIPLIED = blend("sunburst_beam",
			GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);

	// after the depth test's own state, which for no test leaves it as it was
	private static final RenderStateShard.LayeringStateShard OVER_ALL = new RenderStateShard.LayeringStateShard(
			JojoMod.MOD_ID + ":sunburst_over_all", RenderSystem::disableDepthTest, () -> {});

	static final RenderType GLOW = of("sunburst_glow", smooth(PICTURE), SCREENED, false);
	static final RenderType BEAM = of("sunburst_beam", smooth(PICTURE), PREMULTIPLIED, false);
	static final RenderType FLASH = of("sunburst_flash", smooth(FLASH_PICTURE), PREMULTIPLIED, true);
	static final RenderType FLASH_GLOW = of("sunburst_flash_glow", smooth(PICTURE), SCREENED, true);
	static final RenderType FLASH_BEAM = of("sunburst_flash_beam", smooth(PICTURE), PREMULTIPLIED, true);

	private static final Function<ResourceLocation, RenderType> SURFACES = Util.memoize(picture -> of("sunburst_surface",
			new RenderStateShard.TextureStateShard(picture, false, false), PREMULTIPLIED, false));

	private final RenderType direct;
	private final RenderType late;
	private final boolean overAll;

	private SunburstLightType(String name, RenderType direct, RenderType late, boolean overAll) {
		super(JojoMod.MOD_ID + ":" + name, direct.format(), direct.mode(), direct.bufferSize(), direct.affectsCrumbling(),
				direct.sortOnUpload(), direct::setupRenderState, direct::clearRenderState);
		this.direct = direct;
		this.late = late;
		this.overAll = overAll;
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

	/**
	 * For the light on a thing that has this picture, laid over it: the picture's own colours, as far as the corners' alpha goes.
	 * Its empty pixels have to be black.
	 */
	static RenderType surface(ResourceLocation picture) {
		return SURFACES.apply(picture);
	}

	private static RenderStateShard.TextureStateShard smooth(ResourceLocation picture) {
		return new RenderStateShard.TextureStateShard(picture, true, false);
	}

	private static RenderType of(String name, RenderStateShard.TextureStateShard texture, RenderStateShard.TransparencyStateShard blend,
			boolean overAll) {
		return new SunburstLightType(name,
				create(JojoMod.MOD_ID + ":" + name, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, false,
						RenderType.CompositeState.builder()
								.setShaderState(RENDERTYPE_EYES_SHADER)
								.setTextureState(texture)
								.setTransparencyState(blend)
								.setDepthTestState(overAll ? NO_DEPTH_TEST : LEQUAL_DEPTH_TEST)
								.setLayeringState(overAll ? OVER_ALL : NO_LAYERING)
								.setCullState(NO_CULL)
								.setWriteMaskState(COLOR_WRITE)
								.createCompositeState(false)),
				create(JojoMod.MOD_ID + ":" + name + "_late", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, false,
						RenderType.CompositeState.builder()
								.setShaderState(new RenderStateShard.ShaderStateShard(() -> SunburstLightLate.program(overAll)))
								.setTextureState(texture)
								.setTransparencyState(blend)
								.setDepthTestState(NO_DEPTH_TEST)
								.setCullState(NO_CULL)
								.setWriteMaskState(COLOR_WRITE)
								.createCompositeState(false)), overAll);
	}

	@Override
	public void draw(MeshData meshData) {
		if (SunburstLightLate.takes()) {
			SunburstLightLate.keep(meshData, late, overAll);
		}
		else {
			direct.draw(meshData);
		}
	}
}
