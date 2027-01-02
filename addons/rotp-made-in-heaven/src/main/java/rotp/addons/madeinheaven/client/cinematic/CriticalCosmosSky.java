package rotp.addons.madeinheaven.client.cinematic;

import java.io.IOException;

import org.joml.Matrix4fc;
import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;

import rotp.core.api.client.render.ClientSkyRenderContext;
import rotp.core.api.client.render.ClientSkyRenderer;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/**
 * The cosmos past the critical point (program rotp_mih:critical_cosmos): without shaders the sky itself, which the
 * creatures are drawn over since no block is; under a shader pack painted over its final image where the void shell
 * shows (CriticalPointClient). Should the program not load, the sky stays the fog's deep-space colour.
 */
@OnlyIn(Dist.CLIENT)
final class CriticalCosmosSky implements ClientSkyRenderer {
    static final CriticalCosmosSky INSTANCE = new CriticalCosmosSky();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final GpuPassTimer TIMER = new GpuPassTimer("critical_cosmos");
    private static ShaderInstance program;

    private CriticalCosmosSky() {}

    static void onRegisterShaders(RegisterShadersEvent event) {
        program = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), MadeInHeavenAddon.id("critical_cosmos"),
                    DefaultVertexFormat.POSITION), loaded -> program = loaded);
        }
        catch (IOException | RuntimeException failure) {
            LOGGER.error("Unable to load the cosmos past the critical point; its sky stays dark.", failure);
        }
    }

    @Override
    public void render(ClientSkyRenderContext context) {
        CriticalPointClient.View view = CriticalPointClient.view(context.partialTick());
        if (view != null) {
            draw(context.frustumMatrix(), context.projectionMatrix(), UniverseSkyPass.Mask.NONE, view);
        }
    }

    @Override
    public boolean suppressVanillaClouds() {
        return true;
    }

    static boolean ready() {
        return UniverseSkyPass.ready(program);
    }

    static boolean draw(Matrix4fc view, Matrix4fc projection, UniverseSkyPass.Mask mask, CriticalPointClient.View cosmos) {
        TIMER.begin();
        try {
            return UniverseSkyPass.draw(program, view, projection, mask, cosmos.nebula(), cosmos.seconds(), shader -> {
                shader.safeGetUniform("NebulaUp").set(cosmos.up().x, cosmos.up().y, cosmos.up().z);
                shader.safeGetUniform("Reveal").set(cosmos.reveal());
                shader.safeGetUniform("Engulf").set(cosmos.engulf());
                shader.safeGetUniform("Travel").set(cosmos.travel());
                shader.safeGetUniform("DustSpeed").set(cosmos.dustSpeed());
                shader.safeGetUniform("Approach").set(cosmos.approach());
            });
        }
        finally {
            TIMER.end();
        }
    }
}
