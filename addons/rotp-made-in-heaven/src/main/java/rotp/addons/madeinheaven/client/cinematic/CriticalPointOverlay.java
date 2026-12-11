package rotp.addons.madeinheaven.client.cinematic;

import java.io.IOException;

import org.joml.Matrix4f;
import org.slf4j.Logger;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/**
 * The light over the view at the critical crossing, with or without shaders: a GUI layer just above the camera
 * overlays, so it covers the world, the hand and the vignette while the HUD, the air bubbles included, stays readable
 * over it. Under the engulfing light the image is first brightened (the bright parts burn out first), then the rays and
 * the white are laid over it (program rotp_mih:critical_light). Where the program does not load, the white alone stands.
 */
@OnlyIn(Dist.CLIENT)
final class CriticalPointOverlay implements LayeredDraw.Layer {
    static final CriticalPointOverlay INSTANCE = new CriticalPointOverlay();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final GpuPassTimer TIMER = new GpuPassTimer("critical_light");
    private static ShaderInstance program;
    private static boolean loggedFailure;

    private CriticalPointOverlay() {}

    static void onRegisterShaders(RegisterShadersEvent event) {
        program = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), MadeInHeavenAddon.id("critical_light"),
                    DefaultVertexFormat.POSITION), loaded -> program = loaded);
        }
        catch (IOException | RuntimeException failure) {
            LOGGER.error("Unable to load the critical point's light; its white stands alone.", failure);
        }
    }

    @Override
    public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        CriticalPointClient.Light light = CriticalPointClient.light(deltaTracker.getGameTimeDeltaPartialTick(false));
        if (light == null) {
            return;
        }
        graphics.flush();
        TIMER.begin();
        try {
            if (light.gain() > 0.002F) {
                brighten(graphics, Math.min(1.0F, light.gain()));
            }
            ShaderInstance shader = program;
            if (shader != null) {
                float aspect = graphics.guiWidth() / (float) Math.max(1, graphics.guiHeight());
                ScreenPass.draw(shader, 0, ScreenPass.Blend.SCREEN, uniforms -> {
                    uniforms.safeGetUniform("CorePos").set(light.coreX(), light.coreY());
                    uniforms.safeGetUniform("CoreSeen").set(light.coreSeen() ? 1 : 0);
                    uniforms.safeGetUniform("Aspect").set(aspect);
                    uniforms.safeGetUniform("Engulf").set(light.engulf());
                    uniforms.safeGetUniform("White").set(light.white());
                    uniforms.safeGetUniform("Seconds").set(light.seconds());
                });
            }
            else {
                graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), alpha(light.white()) << 24 | 0xFFFFFF);
                graphics.flush();
            }
        }
        catch (RuntimeException | LinkageError failure) {
            if (!loggedFailure) {
                loggedFailure = true;
                LOGGER.warn("The critical point's light could not draw; its white stands alone.", failure);
            }
            graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), alpha(light.white()) << 24 | 0xFFFFFF);
            graphics.flush();
        }
        finally {
            TIMER.end();
        }
    }

    // The image times 1 + gain: what is bright burns out first.
    private static void brighten(GuiGraphics graphics, float gain) {
        Matrix4f pose = graphics.pose().last().pose();
        float width = graphics.guiWidth();
        float height = graphics.guiHeight();
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.DST_COLOR, GlStateManager.DestFactor.ONE);
        try {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            builder.addVertex(pose, 0.0F, 0.0F, 0.0F).setColor(gain, gain, gain, 1.0F);
            builder.addVertex(pose, 0.0F, height, 0.0F).setColor(gain, gain, gain, 1.0F);
            builder.addVertex(pose, width, height, 0.0F).setColor(gain, gain, gain, 1.0F);
            builder.addVertex(pose, width, 0.0F, 0.0F).setColor(gain, gain, gain, 1.0F);
            BufferUploader.drawWithShader(builder.buildOrThrow());
        }
        finally {
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
        }
    }

    private static int alpha(float share) {
        return Math.round(Math.max(0.0F, Math.min(1.0F, share)) * 255.0F);
    }
}
