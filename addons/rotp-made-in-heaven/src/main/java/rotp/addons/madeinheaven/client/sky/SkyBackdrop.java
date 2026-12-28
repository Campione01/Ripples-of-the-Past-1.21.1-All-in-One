package rotp.addons.madeinheaven.client.sky;

import static org.lwjgl.opengl.GL45C.GL_CLAMP_TO_EDGE;
import static org.lwjgl.opengl.GL45C.GL_LINEAR;
import static org.lwjgl.opengl.GL45C.GL_RGBA;
import static org.lwjgl.opengl.GL45C.GL_RGBA8;
import static org.lwjgl.opengl.GL45C.GL_TEXTURE_2D;
import static org.lwjgl.opengl.GL45C.GL_TEXTURE_HEIGHT;
import static org.lwjgl.opengl.GL45C.GL_TEXTURE_INTERNAL_FORMAT;
import static org.lwjgl.opengl.GL45C.GL_TEXTURE_MAG_FILTER;
import static org.lwjgl.opengl.GL45C.GL_TEXTURE_MIN_FILTER;
import static org.lwjgl.opengl.GL45C.GL_TEXTURE_TARGET;
import static org.lwjgl.opengl.GL45C.GL_TEXTURE_WIDTH;
import static org.lwjgl.opengl.GL45C.GL_TEXTURE_WRAP_S;
import static org.lwjgl.opengl.GL45C.GL_TEXTURE_WRAP_T;
import static org.lwjgl.opengl.GL45C.glCopyImageSubData;
import static org.lwjgl.opengl.GL45C.glCreateTextures;
import static org.lwjgl.opengl.GL45C.glDeleteTextures;
import static org.lwjgl.opengl.GL45C.glGetTextureLevelParameteri;
import static org.lwjgl.opengl.GL45C.glGetTextureParameteri;
import static org.lwjgl.opengl.GL45C.glTextureParameteri;
import static org.lwjgl.opengl.GL45C.glTextureStorage2D;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * A copy of the picture the sun's smear is about to be added onto, under a shader pack: the pack's clouds lie in the
 * sky's pixels, so the sky's depth cannot hide the smear behind them, and the smear's program looks at the picture
 * instead (celestial_smear.fsh, behindCloud). The picture is the main render target's colour, which holds the pack's
 * final image when the smear is drawn; when it is not a plain 2D texture there is no copy and the smear is drawn as
 * before.
 */
@OnlyIn(Dist.CLIENT)
final class SkyBackdrop {
    private int copy;
    private int width;
    private int height;
    private int format;

    /** The copy of the picture now, or 0 when it cannot be taken. Needs OpenGL 4.5, as the smear's sky mask does. */
    int capture() {
        RenderSystem.assertOnRenderThread();
        int color = Minecraft.getInstance().getMainRenderTarget().getColorTextureId();
        if (color <= 0 || glGetTextureParameteri(color, GL_TEXTURE_TARGET) != GL_TEXTURE_2D) {
            return 0;
        }
        int w = glGetTextureLevelParameteri(color, 0, GL_TEXTURE_WIDTH);
        int h = glGetTextureLevelParameteri(color, 0, GL_TEXTURE_HEIGHT);
        int f = glGetTextureLevelParameteri(color, 0, GL_TEXTURE_INTERNAL_FORMAT);
        if (f == GL_RGBA) {
            f = GL_RGBA8;
        }
        if (w <= 0 || h <= 0) {
            return 0;
        }
        if (copy != 0 && (w != width || h != height || f != format)) {
            close();
        }
        if (copy == 0) {
            copy = glCreateTextures(GL_TEXTURE_2D);
            glTextureStorage2D(copy, 1, f, w, h);
            glTextureParameteri(copy, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTextureParameteri(copy, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTextureParameteri(copy, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTextureParameteri(copy, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            width = w;
            height = h;
            format = f;
        }
        glCopyImageSubData(color, GL_TEXTURE_2D, 0, 0, 0, 0, copy, GL_TEXTURE_2D, 0, 0, 0, 0, w, h, 1);
        return copy;
    }

    void close() {
        RenderSystem.assertOnRenderThread();
        if (copy != 0) {
            glDeleteTextures(copy);
        }
        copy = 0;
    }
}
