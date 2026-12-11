package rotp.addons.twoh.client.canonfx;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.opengl.GL30C;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** What a step of ours finds and must leave as it was: framebuffers, viewport, tests, masks, blend, textures, program. */
@OnlyIn(Dist.CLIENT)
public record FxGlState(int drawFbo, int readFbo, int[] viewport, boolean blend, boolean depthTest, boolean cull,
                        boolean scissor, int[] scissorBox, boolean depthMask, int activeTexture, int[] textures,
                        @Nullable ShaderInstance shader, int[] blendFunc) {
    public static FxGlState save() {
        int[] viewport = new int[4];
        GL11C.glGetIntegerv(GL11C.GL_VIEWPORT, viewport);
        int[] scissorBox = new int[4];
        GL11C.glGetIntegerv(GL11C.GL_SCISSOR_BOX, scissorBox);
        int[] textures = new int[8];
        for (int i = 0; i < textures.length; i++) {
            textures[i] = RenderSystem.getShaderTexture(i);
        }
        return new FxGlState(GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING),
                GL11C.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING), viewport, GL11C.glIsEnabled(GL11C.GL_BLEND),
                GL11C.glIsEnabled(GL11C.GL_DEPTH_TEST), GL11C.glIsEnabled(GL11C.GL_CULL_FACE),
                GL11C.glIsEnabled(GL11C.GL_SCISSOR_TEST), scissorBox, GL11C.glGetBoolean(GL11C.GL_DEPTH_WRITEMASK),
                GL11C.glGetInteger(GL13C.GL_ACTIVE_TEXTURE), textures, RenderSystem.getShader(),
                new int[] {GL11C.glGetInteger(GL14C.GL_BLEND_SRC_RGB), GL11C.glGetInteger(GL14C.GL_BLEND_DST_RGB),
                        GL11C.glGetInteger(GL14C.GL_BLEND_SRC_ALPHA), GL11C.glGetInteger(GL14C.GL_BLEND_DST_ALPHA)});
    }

    public void restore() {
        for (int i = 0; i < textures.length; i++) {
            RenderSystem.setShaderTexture(i, textures[i]);
        }
        GlStateManager._glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, drawFbo);
        GlStateManager._glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, readFbo);
        GlStateManager._viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        GlStateManager._colorMask(true, true, true, true);
        if (scissor) {
            RenderSystem.enableScissor(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3]);
        } else {
            RenderSystem.disableScissor();
        }
        if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
        RenderSystem.blendFuncSeparate(blendFunc[0], blendFunc[1], blendFunc[2], blendFunc[3]);
        if (depthTest) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
        if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
        RenderSystem.depthMask(depthMask);
        GlStateManager._activeTexture(activeTexture);
        if (shader != null) {
            ShaderInstance previous = shader;
            RenderSystem.setShader(() -> previous);
        }
    }
}
