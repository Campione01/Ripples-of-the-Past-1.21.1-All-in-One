package rotp.core.client.cosmos;

import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL11;

import com.mojang.blaze3d.systems.RenderSystem;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The cosmos fading off the returned world on the general route. During the effect that pack shades the shell dark and its exposure
 * climbs; a world that came back in one frame showed overexposed. Here the world comes back at once under the pack, so its exposure
 * starts to follow, while the last frame's cosmos, frozen where it was on the screen, fades out over it. One fade per effect.
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosReturnFade {
    /** Paints the cosmos over the final image where the mask holds the shell, at an opacity; false when it could not. */
    @FunctionalInterface
    public interface Painter {
        boolean paint(Matrix4fc view, Matrix4fc projection, int mask, int maskWidth, int maskHeight, float opacity);
    }

    /** The cosmos's opacity over the returned world a number of seconds after it began to fade. */
    @FunctionalInterface
    public interface Law {
        float opacity(float seconds);
    }

    private final Painter painter;
    private final Law law;
    private int mask;
    private int maskWidth;
    private int maskHeight;
    private long startedAt;

    public CosmosReturnFade(Painter painter, Law law) {
        this.painter = painter;
        this.law = law;
    }

    /** Nearly whole at first, while the pack still overexposes, then eased out by {@code fadeSeconds}. */
    public static float opacity(float seconds, float fadeSeconds) {
        if (!(seconds > 0.0F)) return 1.0F;
        return 1.0F - CosmosPlatePlan.smooth(seconds / fadeSeconds);
    }

    /** Takes over the last frame's mask, which it deletes when the fade ends or something else begins; false for no mask. */
    public boolean begin(int lastMask, int width, int height) {
        RenderSystem.assertOnRenderThread();
        close();
        if (lastMask == 0) return false;
        mask = lastMask;
        maskWidth = width;
        maskHeight = height;
        startedAt = System.nanoTime();
        return true;
    }

    public boolean active() {
        return mask != 0;
    }

    /** After the pack's final image, while the fade lasts. */
    public void paint(Matrix4fc view, Matrix4fc projection) {
        if (mask == 0) return;
        float opacity = law.opacity((System.nanoTime() - startedAt) * 1.0E-9F);
        if (opacity <= 0.0F || !painter.paint(view, projection, mask, maskWidth, maskHeight, opacity)) {
            close();
        }
    }

    public void close() {
        RenderSystem.assertOnRenderThread();
        if (mask != 0) GL11.glDeleteTextures(mask);
        mask = 0;
    }
}
