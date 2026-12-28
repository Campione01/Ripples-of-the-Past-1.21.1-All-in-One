package rotp.addons.ger.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
final class GerRtzRenderTypes extends RenderType {
    private static final RenderType PARTICLE_STORM = create(
            GoldExperienceRequiemAddon.MOD_ID
                    + ":rtz_particle_storm",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.TRIANGLES,
            BIG_BUFFER_SIZE,
            false,
            false,
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_LIGHTNING_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false));
    private static final RenderType CURTAIN_FILM = create(GoldExperienceRequiemAddon.MOD_ID + ":rtz_curtain_film",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, BIG_BUFFER_SIZE, false, false, CompositeState.builder()
                    .setShaderState(RENDERTYPE_LIGHTNING_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false));
    /** What is behind is multiplied by the vertex colour: the share of it that stays. */
    private static final TransparencyStateShard HAZE_TRANSPARENCY = new TransparencyStateShard(
            GoldExperienceRequiemAddon.MOD_ID + ":haze_transparency", () -> {
                RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.SRC_COLOR,
                        GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
            }, () -> {
                RenderSystem.disableBlend();
                RenderSystem.defaultBlendFunc();
            });
    private static final RenderType CURTAIN_HAZE = create(GoldExperienceRequiemAddon.MOD_ID + ":rtz_curtain_haze",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, BIG_BUFFER_SIZE, false, false, CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(HAZE_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false));

    @Deprecated
    private GerRtzRenderTypes(
            String name,
            VertexFormat format,
            VertexFormat.Mode mode,
            int bufferSize,
            boolean affectsCrumbling,
            boolean sortOnUpload,
            Runnable setupState,
            Runnable clearState) {
        super(
                name,
                format,
                mode,
                bufferSize,
                affectsCrumbling,
                sortOnUpload,
                setupState,
                clearState);
    }

    static RenderType particleStorm() {
        return PARTICLE_STORM;
    }

    static RenderType curtainFilm() {
        return CURTAIN_FILM;
    }

    static RenderType curtainHaze() {
        return CURTAIN_HAZE;
    }
}
