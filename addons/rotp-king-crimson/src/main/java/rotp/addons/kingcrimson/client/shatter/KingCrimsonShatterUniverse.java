package rotp.addons.kingcrimson.client.shatter;

import java.io.IOException;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;

import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.core.client.cosmos.CosmosFinalPaint;

/**
 * The universe the owner accepted in the ITRP pack, in a program the mod owns: for packs that do not declare the void, painted over
 * their final image where the shell was drawn, and with no shaders, as the sky. It is one fullscreen pass (the core's final paint)
 * and only runs in an erase.
 */
@OnlyIn(Dist.CLIENT)
public final class KingCrimsonShatterUniverse {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static ShaderInstance program;
    private static boolean failureLogged;
    private static final Matrix4f INVERSE = new Matrix4f();

    private KingCrimsonShatterUniverse() {}

    public static void onRegisterShaders(RegisterShadersEvent event) {
        program = null;
        try {
            event.registerShader(
                    new ShaderInstance(event.getResourceProvider(), KingCrimsonAddon.id("time_erase_universe"), DefaultVertexFormat.POSITION),
                    loaded -> program = loaded);
        } catch (IOException | RuntimeException failure) {
            LOGGER.error("Unable to load King Crimson's universe; the shell's own stars stay.", failure);
        }
    }

    /** Behind everything, with no mask: false when the program did not load, and the old sky stays. */
    public static boolean drawSky(Matrix4fc view, Matrix4fc projection) {
        return draw(view, projection, 0, 0, 0, 1.0F);
    }

    /**
     * After the pack's final pass: only where {@code mask}, the depth before the shell was moved, still holds the marker, and with
     * {@code opacity} below 1 as a layer that much of the way over the pack's image.
     */
    public static boolean paintOverFinal(Matrix4fc view, Matrix4fc projection, int mask, int maskWidth, int maskHeight, float opacity) {
        return mask != 0 && opacity > 0.0F && draw(view, projection, mask, maskWidth, maskHeight, Math.min(opacity, 1.0F));
    }

    private static boolean draw(Matrix4fc view, Matrix4fc projection, int mask, int maskWidth, int maskHeight, float opacity) {
        ShaderInstance shader = program;
        if (shader == null) return false;
        try {
            // The program is generated from the pack's sources and has no opacity of its own, so the blend carries it. The mask's
            // one-pixel soft edge then takes the layer's whole share, for the half second the fade lasts.
            CosmosFinalPaint.draw(shader, mask, opacity, uniforms -> {
                uniforms.safeGetUniform("InvViewProj").set(INVERSE.set(projection).mul(view).invert());
                uniforms.safeGetUniform("PixelAngle").set(2.0F / (projection.m11() * CosmosFinalPaint.viewportHeight()));
                uniforms.safeGetUniform("MaskSize").set((float) maskWidth, (float) maskHeight);
                uniforms.safeGetUniform("UseMask").set(mask != 0 ? 1 : 0);
            });
            return true;
        } catch (RuntimeException | LinkageError failure) {
            if (!failureLogged) {
                failureLogged = true;
                LOGGER.warn("King Crimson's universe could not draw; the shell's own stars stay.", failure);
            }
            return false;
        }
    }
}
