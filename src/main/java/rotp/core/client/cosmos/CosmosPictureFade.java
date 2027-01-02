package rotp.core.client.cosmos;

import org.slf4j.Logger;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import rotp.core.client.shader.ModShaders;
import rotp.core.core.JojoMod;

/**
 * An effect's last finished picture, fading off the world that came back in one frame: the world is under it from the first moment, so
 * a shader pack's exposure follows it, and whoever stood in the effect goes with it. {@link CosmosReturnFade} fades the cosmos alone
 * and leaves holes where bodies stood. One per effect; all of it on the render thread at the end of AFTER_LEVEL, where neither the
 * crosshair nor the HUD is in the picture yet. It holds a {@link CosmosPicture} from the first {@link #keep} to {@link #close}.
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosPictureFade {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static ShaderInstance program;
    private static boolean failureLogged;

    private final CosmosReturnFade.Law law;
    private final CosmosPicture picture = new CosmosPicture();
    private boolean fading;
    private float seconds;
    private long paintedAtNanos;

    public CosmosPictureFade(CosmosReturnFade.Law law) {
        this.law = law;
    }

    public static void loadCoreShader(RegisterShadersEvent event) {
        ModShaders.loadPrivateTargetCoreShader(event, JojoMod.resLoc("cosmos_picture"), DefaultVertexFormat.POSITION,
                shader -> program = shader);
    }

    /** Keeps the picture as it is now, in every frame of the effect: nobody knows which one is the last. */
    public void keep() {
        fading = false;
        picture.take();
    }

    /** The effect is over and its world is back: from now on {@link #paint} fades what was kept. False when nothing was. */
    public boolean begin() {
        if (picture.texture() == 0 || fading) return false;
        fading = true;
        seconds = 0.0F;
        paintedAtNanos = System.nanoTime();
        return true;
    }

    /** Over the finished picture of the returned world, while the fade lasts. It stands still while the game is paused. */
    public void paint() {
        if (!fading) return;
        Minecraft minecraft = Minecraft.getInstance();
        long now = System.nanoTime();
        if (!minecraft.isPaused()) seconds += (now - paintedAtNanos) * 1.0E-9F;
        paintedAtNanos = now;
        float opacity = law.opacity(seconds);
        if (program == null || opacity <= 0.0F || !picture.fits(minecraft.getMainRenderTarget())) {
            close();
            return;
        }
        try {
            CosmosFinalPaint.draw(program, picture.texture(), Math.min(opacity, 1.0F), uniforms -> {});
        } catch (RuntimeException | LinkageError failure) {
            close();
            if (!failureLogged) {
                failureLogged = true;
                LOGGER.warn("An effect's last picture could not be drawn; the world comes back at once.", failure);
            }
        }
    }

    /** Gives the picture back; nothing fades any more. */
    public void close() {
        RenderSystem.assertOnRenderThread();
        picture.close();
        fading = false;
    }
}
