package rotp.addons.madeinheaven.client.cinematic;

import java.util.function.Consumer;

import org.lwjgl.opengl.GL11;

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
 * One full-screen pass of a program of POSITION format drawn as a single screen-covering triangle (rotp_mih:universe_sky
 * as its vertex stage), with the blend the light needs: added (ADD), laid over with a screen blend (SCREEN), or the
 * image brightened by the program's colour (GAIN). The core's final paint blends by alpha only. Its sampler 0 is the
 * texture the caller gives, 0 for none; the state is put back afterwards, also when the draw throws.
 */
@OnlyIn(Dist.CLIENT)
public final class ScreenPass {
    public enum Blend {
        ADD(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE),
        SCREEN(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR),
        GAIN(GlStateManager.SourceFactor.DST_COLOR, GlStateManager.DestFactor.ONE);

        final GlStateManager.SourceFactor source;
        final GlStateManager.DestFactor destination;

        Blend(GlStateManager.SourceFactor source, GlStateManager.DestFactor destination) {
            this.source = source;
            this.destination = destination;
        }
    }

    private ScreenPass() {}

    public static void draw(ShaderInstance shader, int texture, Blend blend, Consumer<ShaderInstance> uniforms) {
        draw(shader, texture, -1, blend, uniforms);
    }

    /** As {@link #draw(ShaderInstance, int, Blend, Consumer)}, with {@code second} as sampler 1; -1 leaves sampler 1 alone. */
    public static void draw(ShaderInstance shader, int texture, int second, Blend blend, Consumer<ShaderInstance> uniforms) {
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        int previousTexture = RenderSystem.getShaderTexture(0);
        int previousSecond = RenderSystem.getShaderTexture(1);
        try {
            uniforms.accept(shader);
            RenderSystem.setShaderTexture(0, texture);
            if (second >= 0) {
                RenderSystem.setShaderTexture(1, second);
            }
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(blend.source, blend.destination);
            RenderSystem.setShader(() -> shader);
            BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
            builder.addVertex(-1.0F, -1.0F, 0.0F);
            builder.addVertex(3.0F, -1.0F, 0.0F);
            builder.addVertex(-1.0F, 3.0F, 0.0F);
            BufferUploader.drawWithShader(builder.buildOrThrow());
        }
        finally {
            RenderSystem.setShaderTexture(0, previousTexture);
            if (second >= 0) {
                RenderSystem.setShaderTexture(1, previousSecond);
            }
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            if (depthTest) {
                RenderSystem.enableDepthTest();
            }
            if (cull) {
                RenderSystem.enableCull();
            }
        }
    }
}
