package rotp.addons.twoh.client.realm;

import static org.lwjgl.opengl.GL33C.*;

import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFxGl;

/**
 * The old world's last picture for a seamless transfer (ADDENDUM-63): a copy of the main target, taken after the world
 * and any shader pack's final pass and before the HUD (each frame while a transfer may come), or of the whole last
 * frame when a Before comes unannounced. One colour texture the main target's size; raw GL with the state put back.
 */
@OnlyIn(Dist.CLIENT)
final class HeavenSeamlessPicture {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static int texture;
    private static int fbo;
    private static int width;
    private static int height;
    private static boolean failed;

    private HeavenSeamlessPicture() {}

    /** Copies the main target's colour into the picture; false (once logged) when GL refuses. */
    static boolean take(RenderTarget main) {
        RenderSystem.assertOnRenderThread();
        if (failed || main.frameBufferId <= 0 || main.width <= 0 || main.height <= 0) {
            return false;
        }
        try {
            RealFxGl.saving(() -> {
                if (texture == 0 || width != main.width || height != main.height) {
                    allocate(main.width, main.height);
                }
                glBindFramebuffer(GL_READ_FRAMEBUFFER, main.frameBufferId);
                glReadBuffer(GL_COLOR_ATTACHMENT0);
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, fbo);
                glDisable(GL_SCISSOR_TEST);
                glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
            });
            return true;
        } catch (RuntimeException | LinkageError e) {
            failed = true;
            LOGGER.warn("Heaven seamless: the old picture could not be copied; realm transfers keep the transition screen.", e);
            release();
            return false;
        }
    }

    private static void allocate(int w, int h) {
        release();
        texture = RealFxGl.texture2d(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, w, h, false, 1);
        fbo = RealFxGl.framebuffer(texture);
        width = w;
        height = h;
    }

    static int texture() {
        return texture;
    }

    static int width() {
        return width;
    }

    static int height() {
        return height;
    }

    static boolean held() {
        return texture != 0;
    }

    /** GL refused once: no more copies this session, the transition screen stays. */
    static boolean failed() {
        return failed;
    }

    /** Frees the copy (about 37 MB at 4K) when no transfer can come; the next one makes it again. */
    static void release() {
        RenderSystem.assertOnRenderThread();
        RealFxGl.deleteFramebuffer(fbo);
        RealFxGl.deleteTexture(texture);
        fbo = 0;
        texture = 0;
        width = 0;
        height = 0;
    }

    static void close() {
        release();
        failed = false;
    }
}
