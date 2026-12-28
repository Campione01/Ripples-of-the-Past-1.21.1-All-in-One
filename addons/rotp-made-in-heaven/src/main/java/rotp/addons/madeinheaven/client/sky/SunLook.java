package rotp.addons.madeinheaven.client.sky;

import java.nio.FloatBuffer;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL45C;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The one colour the running shader pack gives its own sun at every height, and how bright its white is, noted from its finished picture
 * while that sun still goes round (PFB-17, program rotp_mih:sun_look); each new look goes into the older ones by a share. In this colour
 * CelestialSmear draws the trail of a sun the pack itself can only show in one place a frame; the shape is not the pack's, for in its
 * picture the sun's bloom, halo and glare belong to it too. Where the player has not looked, the heights around stand for it, and without
 * any the light's way through the air. Beside it, for every frame of the trail, how blue the open sky is at every height, by which the
 * trail knows the clouds, and how far the sun stands in them. It never leaves the graphics card. The shape, SunProfile's table, is kept
 * here too.
 */
@OnlyIn(Dist.CLIENT)
final class SunLook {
    /** The sun's colour, the open sky's blue, and how far the sun stands in clouds. */
    private static final int COLUMNS = 3;
    private static final int ROWS = 32;
    /** Lower than this the sun is half in the haze and the hills. */
    private static final float LOWEST = 0.03F;
    private static final Matrix4f IDENTITY = new Matrix4f();

    @Nullable private TextureTarget notes;
    private int profile;

    /** SunProfile's table as a texture, made when first asked for. */
    int profile() {
        if (profile == 0) {
            float[] table = SunProfile.table();
            FloatBuffer texels = MemoryUtil.memAllocFloat(table.length);
            try {
                texels.put(table).flip();
                int texture = GL45C.glCreateTextures(GL45C.GL_TEXTURE_2D);
                GL45C.glTextureStorage2D(texture, 1, GL45C.GL_RGBA16F, SunProfile.ALONG, SunProfile.BESIDE);
                GL45C.glTextureParameteri(texture, GL45C.GL_TEXTURE_MIN_FILTER, GL45C.GL_LINEAR);
                GL45C.glTextureParameteri(texture, GL45C.GL_TEXTURE_MAG_FILTER, GL45C.GL_LINEAR);
                GL45C.glTextureParameteri(texture, GL45C.GL_TEXTURE_WRAP_S, GL45C.GL_CLAMP_TO_EDGE);
                GL45C.glTextureParameteri(texture, GL45C.GL_TEXTURE_WRAP_T, GL45C.GL_CLAMP_TO_EDGE);
                StarTrails.readFromTheStart();
                GL45C.glTextureSubImage2D(texture, 0, 0, 0, SunProfile.ALONG, SunProfile.BESIDE, GL45C.GL_RGBA, GL45C.GL_FLOAT, texels);
                profile = texture;
            }
            finally {
                MemoryUtil.memFree(texels);
            }
        }
        return profile;
    }

    /**
     * The notes, made when first asked for: empty where nothing has been seen. Like forget, to be called over the finished picture: the
     * main target is bound again afterwards, with the whole of it as the viewport.
     */
    TextureTarget notes() {
        TextureTarget target = notes;
        if (target == null) {
            target = new TextureTarget(COLUMNS, ROWS, false, Minecraft.ON_OSX);
            target.setFilterMode(GL30C.GL_LINEAR);
            target.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
            notes = target;
            forget();
        }
        return target;
    }

    /** Another pack may run by now. */
    void forget() {
        if (notes != null) {
            notes.clear(Minecraft.ON_OSX);
            Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
        }
    }

    /** Whether the pack's sun stands before the camera and over the horizon. */
    static boolean isInView(Matrix4fc viewProjection, Vector3fc sunAt) {
        Vector4f seen = viewProjection.transform(new Vector4f(sunAt, 1.0F));
        return sunAt.y() > LOWEST && seen.w > 0.0F && Math.abs(seen.x) < seen.w && Math.abs(seen.y) < seen.w;
    }

    /**
     * Looks at the sky once, and at the sun.
     *
     * @param mask       where the sky shows
     * @param picture    a copy of the finished picture
     * @param sunAt      where the pack's sun is in it, one long
     * @param atTheSun   whether it is to be noted: it goes round, and stands clear before the camera
     */
    void note(ShaderInstance shader, VertexBuffer screen, Matrix4fc viewProjection, int mask, int maskWidth, int maskHeight, int marker,
            int picture, Vector3fc sunAt, boolean atTheSun) {
        TextureTarget target = notes();
        int previousMask = RenderSystem.getShaderTexture(0);
        int previousPicture = RenderSystem.getShaderTexture(1);
        int[] viewport = new int[4];
        GL30C.glGetIntegerv(GL30C.GL_VIEWPORT, viewport);
        shader.safeGetUniform("ViewProj").set(new Matrix4f(viewProjection));
        shader.safeGetUniform("InvViewProj").set(new Matrix4f(viewProjection).invert());
        shader.safeGetUniform("Looks").set(atTheSun ? 1 : 0);
        shader.safeGetUniform("MaskSize").set((float) maskWidth, (float) maskHeight);
        shader.safeGetUniform("MarkerA").set(marker);
        shader.safeGetUniform("MarkerB").set(marker);
        shader.safeGetUniform("SunAt").set(sunAt.x(), sunAt.y(), sunAt.z());
        shader.safeGetUniform("Height").set((float) (Math.asin(Math.max(0.0F, Math.min(1.0F, sunAt.y()))) / (Math.PI * 0.5D)));
        shader.safeGetUniform("Rows").set((float) ROWS);
        try {
            target.bindWrite(true);
            RenderSystem.setShaderTexture(0, mask);
            RenderSystem.setShaderTexture(1, picture);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            // the colours are kept times their share, which is the alpha
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                    GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            screen.bind();
            screen.drawWithShader(IDENTITY, IDENTITY, shader);
        }
        finally {
            VertexBuffer.unbind();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.setShaderTexture(0, previousMask);
            RenderSystem.setShaderTexture(1, previousPicture);
            Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
            RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        }
    }

    void close() {
        if (profile != 0) {
            GlStateManager._deleteTexture(profile);
            profile = 0;
        }
        if (notes != null) {
            notes.destroyBuffers();
            notes = null;
            Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
        }
    }
}
