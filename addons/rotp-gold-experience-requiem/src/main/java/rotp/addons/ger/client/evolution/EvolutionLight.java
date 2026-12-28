package rotp.addons.ger.client.evolution;

import java.util.function.Function;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.client.GerRtzPackAccess;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandEntityRenderState.ObstructionRenderMode;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.client.shader.ModShaders;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/**
 * {@link RenderType#eyes} for light on Gold Experience under a shader pack. The core lays a translucent Stand over the pack's
 * finished picture, so light drawn into the world lies under it; this one goes with the Stand, after its body.
 */
final class EvolutionLight extends RenderType {
    /** The alpha, of 255, its vertices carry: the core's Stand layer drops what covers nothing, so the least it can hold. */
    static final int COVERAGE = 1;

    private static final TransparencyStateShard LIGHT_OVER_COVERAGE = new TransparencyStateShard(
            GoldExperienceRequiemAddon.MOD_ID + ":evolution_light", () -> {
                RenderSystem.enableBlend();
                RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
            }, () -> {
                RenderSystem.disableBlend();
                RenderSystem.defaultBlendFunc();
            });
    private static ShaderInstance program;
    private static final Function<ResourceLocation, RenderType> WITH_STAND = Util.memoize(texture -> create(
            GoldExperienceRequiemAddon.MOD_ID + ":evolution_light", DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS, 1536, false, true, CompositeState.builder()
                    .setShaderState(new ShaderStateShard(() -> program))
                    .setTextureState(new TextureStateShard(texture, false, false))
                    .setTransparencyState(LIGHT_OVER_COVERAGE)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false)));

    private EvolutionLight(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
            boolean affectsCrumbling, boolean sortOnUpload, Runnable setupState, Runnable clearState) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
    }

    static void registerShader(RegisterShadersEvent event) {
        program = null;
        ModShaders.loadPrivateTargetCoreShader(event, ResourceLocation.withDefaultNamespace("rendertype_eyes"),
                DefaultVertexFormat.NEW_ENTITY, shader -> program = shader);
    }

    /** Whether the Stand being drawn has its body laid over the finished picture, so that {@link #withStand} is needed. */
    static boolean needed(StandEntityRenderState stand) {
        return program != null && stand.alpha > 0.0F && stand.alpha < 1.0F
                && stand.obstructionRenderMode != ObstructionRenderMode.CLASSIC_OUTLINE
                && ClientRenderCompatibility.snapshot().irisShaderPackInUse()
                && !EntityMaskPostEffect.isCapturePass() && !GerRtzPackAccess.inShadowPass();
    }

    /** Another type at every call; only for a layer of the Stand, in the buffers that layer is given. */
    static RenderType withStand(ResourceLocation texture) {
        RenderType world = RenderType.eyes(texture);
        return ModRenderTypes.standSurfaceOverlay(WITH_STAND.apply(texture), () -> program, world, world);
    }
}
