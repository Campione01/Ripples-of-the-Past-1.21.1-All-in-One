package rotp.core.client.cosmos;

import java.util.function.BooleanSupplier;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The last resort under a shader pack, a GUI layer below everything: when the shell or the plates could not be drawn through the
 * pack, a dark tint over the whole screen and a slowly drifting texture over it stand for the cosmos. It must never cover world
 * rendering that worked, so it draws only while {@code active} says so. Register it with {@code registerBelowAll}.
 */
@OnlyIn(Dist.CLIENT)
public class CosmosGuiFallback implements LayeredDraw.Layer {
    private final BooleanSupplier active;
    private final ResourceLocation overlay;
    private final int backgroundTint;
    private final float overlayAlpha;
    private final float uvSpan;

    public CosmosGuiFallback(BooleanSupplier active, ResourceLocation overlay, int backgroundTint, float overlayAlpha, float uvSpan) {
        this.active = active;
        this.overlay = overlay;
        this.backgroundTint = backgroundTint;
        this.overlayAlpha = overlayAlpha;
        this.uvSpan = uvSpan;
    }

    @Override
    public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        if (!active.getAsBoolean()) {
            return;
        }

        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        try {
            RenderSystem.defaultBlendFunc();
            graphics.fill(0, 0, width, height, backgroundTint);
            graphics.flush();
            // flushing the fill ends the gui render type, which turns blending off and depth testing back on, so the
            // semi-transparent overlay below would otherwise draw as opaque blotches
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            Minecraft.getInstance().getTextureManager()
                    .getTexture(overlay)
                    .setFilter(true, false);
            float animation = (Minecraft.getInstance().level.getGameTime()
                    + deltaTracker.getGameTimeDeltaPartialTick(false))
                    * 0.015F;
            float u0 = 0.11F
                    + (float) Math.sin(animation) * 0.09F;
            float v0 = 0.11F
                    + (float) Math.cos(animation * 0.83F) * 0.09F;
            drawOverlay(
                    graphics,
                    width,
                    height,
                    u0,
                    v0,
                    u0 + uvSpan,
                    v0 + uvSpan);
        }
        finally {
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
        }
    }

    private void drawOverlay(
            GuiGraphics graphics,
            int width,
            int height,
            float minU,
            float minV,
            float maxU,
            float maxV) {
        RenderSystem.setShaderTexture(0, overlay);
        RenderSystem.setShader(
                GameRenderer::getPositionTexColorShader);
        BufferBuilder builder = Tesselator.getInstance().begin(
                VertexFormat.Mode.QUADS,
                DefaultVertexFormat.POSITION_TEX_COLOR);
        var matrix = graphics.pose().last().pose();
        builder.addVertex(matrix, 0.0F, 0.0F, -90.0F)
                .setUv(minU, minV)
                .setColor(1.0F, 1.0F, 1.0F, overlayAlpha);
        builder.addVertex(matrix, 0.0F, height, -90.0F)
                .setUv(minU, maxV)
                .setColor(1.0F, 1.0F, 1.0F, overlayAlpha);
        builder.addVertex(matrix, width, height, -90.0F)
                .setUv(maxU, maxV)
                .setColor(1.0F, 1.0F, 1.0F, overlayAlpha);
        builder.addVertex(matrix, width, 0.0F, -90.0F)
                .setUv(maxU, minV)
                .setColor(1.0F, 1.0F, 1.0F, overlayAlpha);
        BufferUploader.drawWithShader(builder.buildOrThrow());
    }
}
