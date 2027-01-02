package rotp.addons.madeinheaven.client.cinematic;

import java.util.function.Consumer;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.client.cosmos.CosmosFinalPaint;
import rotp.core.client.cosmos.CosmosPicture;
import rotp.core.client.cosmos.CosmosShellDepth;

import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * One full-screen pass of the cinematic's sky programs (BlackHoleSky, BigBangSky): with no shaders as the sky itself, and
 * under a shader pack over its final image where the void shell's mask says the shell shows (the core's final paint).
 */
@OnlyIn(Dist.CLIENT)
final class UniverseSkyPass {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Matrix4f INVERSE = new Matrix4f();
    private static final CosmosPicture PICTURE = new CosmosPicture();
    private static boolean failureLogged;

    /** Where the shell shows this frame, under a shader pack; NONE behind everything. */
    record Mask(int texture, int width, int height) {
        static final Mask NONE = new Mask(0, 0, 0);
    }

    private UniverseSkyPass() {}

    /** With the void shell: the copy of the pack's picture goes. */
    static void close() {
        PICTURE.close();
    }

    /** Whether {@link #draw} is sure to paint with this program: it is there, and no draw has ever failed. */
    static boolean ready(ShaderInstance program) {
        return program != null && !failureLogged;
    }

    /** False when the program did not load or the draw failed; the caller then has its fallback. */
    static boolean draw(ShaderInstance program, Matrix4fc view, Matrix4fc projection, Mask mask, Vector3fc holeDirection,
            float seconds, Consumer<ShaderInstance> own) {
        if (program == null) {
            return false;
        }
        try {
            Consumer<ShaderInstance> uniforms = shader -> {
                shader.safeGetUniform("InvViewProj").set(INVERSE.set(projection).mul(view).invert());
                shader.safeGetUniform("PixelAngle").set(2.0F / (projection.m11() * CosmosFinalPaint.viewportHeight()));
                shader.safeGetUniform("MaskSize").set((float) mask.width(), (float) mask.height());
                shader.safeGetUniform("UseMask").set(mask.texture() != 0 ? 1 : 0);
                shader.safeGetUniform("MarkerA").set(CosmosShellDepth.bits(CinematicShell.DEPTH));
                shader.safeGetUniform("MarkerB").set(CosmosShellDepth.bits(CinematicShell.READ_BACK_DEPTH));
                shader.safeGetUniform("HoleDir").set(holeDirection.x(), holeDirection.y(), holeDirection.z());
                shader.safeGetUniform("Seconds").set(seconds);
                own.accept(shader);
            };
            if (mask.texture() == 0) {
                CosmosFinalPaint.draw(program, 0, 1.0F, uniforms);
            }
            else {
                PICTURE.take();
                CosmosFinalPaint.drawOver(program, mask.texture(), PICTURE.texture(), uniforms);
            }
            return true;
        }
        catch (RuntimeException | LinkageError failure) {
            if (!failureLogged) {
                failureLogged = true;
                LOGGER.warn("The universe's sky could not draw; its plain colours stay.", failure);
            }
            return false;
        }
    }
}
