package rotp.core.client.cosmos;

import java.util.function.Consumer;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.system.MemoryStack;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * One fullscreen pass of an effect's own program after a pack's final image, at AFTER_LEVEL: the general route's cosmos, painted at
 * display resolution where its mask says the shell shows. The program is the effect's (a core shader of POSITION format drawn as one
 * screen-covering triangle); its sampler 0 is the mask the caller gives, and its other uniforms are the caller's to set. Below full
 * opacity the pass is a layer that much of the way over the image, carried by the blend.
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosFinalPaint {
    private CosmosFinalPaint() {}

    /**
     * Draws {@code shader} over the whole viewport with no depth test; throws if the draw fails, with the state put back.
     *
     * @param texture what the program's sampler 0 reads: a mask, or 0 for none
     */
    public static void draw(ShaderInstance shader, int texture, float opacity, Consumer<ShaderInstance> uniforms) {
        drawPass(shader, texture, opacity, uniforms);
    }

    /**
     * The same at full opacity for a program that also reads the picture it is drawn over (jojo_ripples:cosmos_edge.glsl).
     *
     * @param mask    what the program's sampler 0 reads
     * @param picture what its sampler 1 reads: a {@link CosmosPicture}'s texture
     */
    public static void drawOver(ShaderInstance shader, int mask, int picture, Consumer<ShaderInstance> uniforms) {
        int previousTexture = RenderSystem.getShaderTexture(1);
        RenderSystem.setShaderTexture(1, picture);
        try {
            drawPass(shader, mask, 1.0F, uniforms);
        } finally {
            RenderSystem.setShaderTexture(1, previousTexture);
        }
    }

    private static void drawPass(ShaderInstance shader, int texture, float opacity, Consumer<ShaderInstance> uniforms) {
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        int previousTexture = RenderSystem.getShaderTexture(0);
        try {
            uniforms.accept(shader);
            // A draw fills every sampler from these slots, so setSampler would be overwritten.
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            if (opacity < 1.0F) {
                // A program with no opacity of its own: the blend carries it.
                GL14.glBlendColor(0.0F, 0.0F, 0.0F, opacity);
                RenderSystem.blendFunc(GlStateManager.SourceFactor.CONSTANT_ALPHA, GlStateManager.DestFactor.ONE_MINUS_CONSTANT_ALPHA);
            } else {
                RenderSystem.defaultBlendFunc();
            }
            RenderSystem.setShader(() -> shader);
            BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
            builder.addVertex(-1.0F, -1.0F, 0.0F);
            builder.addVertex(3.0F, -1.0F, 0.0F);
            builder.addVertex(-1.0F, 3.0F, 0.0F);
            BufferUploader.drawWithShader(builder.buildOrThrow());
        } finally {
            RenderSystem.setShaderTexture(0, previousTexture);
            RenderSystem.depthMask(true);
            if (opacity < 1.0F) GL14.glBlendColor(0.0F, 0.0F, 0.0F, 0.0F);
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
            if (depthTest) RenderSystem.enableDepthTest();
            if (cull) RenderSystem.enableCull();
        }
    }

    /** The current viewport's height in pixels, at least 1: what a pixel's angle is measured against. */
    public static int viewportHeight() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var viewport = stack.mallocInt(4);
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            return Math.max(1, viewport.get(3));
        }
    }
}
